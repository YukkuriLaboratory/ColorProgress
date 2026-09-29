package net.yukulab.colorprogress

import io.netty.channel.embedded.EmbeddedChannel
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.sounds.SoundSource
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBreathEntity
import net.yukulab.colorprogress.registry.ModEntities

class GontaroBreathSoundGameTest {
    @GameTest
    fun successfulBreathSendsLaunchSound(helper: GameTestHelper) {
        verifyLaunchSound(helper, BossPhase.GREEN, true)
    }

    @GameTest
    fun redPhaseDoesNotSendLaunchSound(helper: GameTestHelper) {
        verifyLaunchSound(helper, BossPhase.RED, false)
    }

    private fun verifyLaunchSound(helper: GameTestHelper, phase: BossPhase, shouldFire: Boolean) {
        val player = helper.makeMockServerPlayer(GameType.SURVIVAL) as ServerPlayer
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 30, 1))
        val brush = helper.spawn(ModEntities.GONTARO_BRUSH, BlockPos(7, 35, 7))
        val observer = helper.makeMockServerPlayer(GameType.SURVIVAL) as ServerPlayer
        val players = helper.level.server.playerList.players
        val channels = listOf(player, observer).map { listener ->
            val connection = Connection(PacketFlow.SERVERBOUND)
            val channel = EmbeddedChannel(connection)
            listener.connection = ServerGamePacketListenerImpl(
                helper.level.server,
                connection,
                listener,
                CommonListenerCookie.createInitial(listener.gameProfile, false),
            )
            helper.level.addNewPlayer(listener)
            // Sound broadcasts iterate the server player list, not just the level's players.
            check(players.add(listener))
            channel
        }
        var breath: GontaroBreathEntity? = null
        try {
            player.setPos(boss.x + 5.0, boss.eyeY, boss.z)
            // The observer is outside the old sound's 16-block range, but within the louder cue's range.
            observer.setPos(brush.x + 24.0, brush.y, brush.z)
            boss.setPhase(phase.number)
            check(player.gameMode() == GameType.SURVIVAL && player.isAlive)
            channels.forEach { check(receivedSounds(it).isEmpty()) { "Unexpected sound before firing" } }

            breath = boss.fireBreathAt(player)
            val soundPackets = channels.map(::receivedSounds)
            if (shouldFire) {
                val fired = checkNotNull(breath) { "GREEN phase must fire a breath" }
                check(helper.level.getEntity(fired.uuid) === fired) { "Breath must be spawned in the level" }
                soundPackets.forEachIndexed { index, sounds ->
                    check(sounds.size == 1) { "Listener $index expected one launch sound packet, got ${sounds.size}" }
                    val sound = sounds.single()
                    check(sound.sound.unwrapKey().orElseThrow().identifier().toString() == "minecraft:item.bucket.fill") {
                        "Breath launch must use the water bucket fill cue"
                    }
                    check(sound.source == SoundSource.HOSTILE) { "Launch sound must use the hostile category" }
                    check(sound.volume == 2.0f && sound.pitch == 1.2f) { "Unexpected launch volume or pitch" }
                    // Packet accessors return floats; distant test origins lose fractional block precision.
                    check(
                        kotlin.math.abs(sound.x - fired.x.toFloat()) <= 0.125f &&
                            kotlin.math.abs(sound.y - fired.y.toFloat()) <= 0.125f &&
                            kotlin.math.abs(sound.z - fired.z.toFloat()) <= 0.125f,
                    ) { "Launch sound must originate at the brush: sound=(${sound.x},${sound.y},${sound.z}), breath=${fired.position()}" }
                    println(
                        "Gontaro launch sound: listener=$index, origin=(${sound.x},${sound.y},${sound.z}), " +
                            "volume=${sound.volume}, pitch=${sound.pitch}, sound=${sound.sound.unwrapKey().orElseThrow()}",
                    )
                }
            } else {
                check(breath == null) { "RED phase must not fire a breath" }
                check(soundPackets.all { it.isEmpty() }) { "A rejected breath must not send a launch sound packet" }
            }
        } finally {
            breath?.discard()
            boss.discard()
            brush.discard()
            listOf(player, observer).forEach {
                players.remove(it)
                it.discard()
            }
            channels.forEach { it.finishAndReleaseAll() }
        }
        helper.succeed()
    }

    private fun receivedSounds(channel: EmbeddedChannel): List<ClientboundSoundPacket> {
        channel.runPendingTasks()
        val sounds = mutableListOf<ClientboundSoundPacket>()
        while (true) {
            val packet = channel.readOutbound<Any>() ?: break
            if (packet is ClientboundSoundPacket) sounds.add(packet)
        }
        return sounds
    }
}
