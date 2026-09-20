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
        val connection = Connection(PacketFlow.SERVERBOUND)
        val channel = EmbeddedChannel(connection)
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 30, 1))
        val players = helper.level.server.playerList.players
        var breath: GontaroBreathEntity? = null
        try {
            player.connection = ServerGamePacketListenerImpl(
                helper.level.server,
                connection,
                player,
                CommonListenerCookie.createInitial(player.gameProfile, false),
            )
            player.setPos(boss.x + 5.0, boss.eyeY, boss.z)
            helper.level.addNewPlayer(player)
            // Sound broadcasts iterate the server player list, not just the level's players.
            check(players.add(player))
            boss.setPhase(phase.number)
            check(channel.isOpen && connection.isConnected)
            check(player.gameMode() == GameType.SURVIVAL && player.isAlive)
            check(receivedSounds(channel).isEmpty()) { "Unexpected sound before firing" }

            breath = boss.fireBreathAt(player)
            val sounds = receivedSounds(channel).filter {
                it.sound.unwrapKey().orElseThrow().identifier().toString() == "minecraft:entity.splash_potion.throw"
            }
            if (shouldFire) {
                val fired = checkNotNull(breath) { "GREEN phase must fire a breath" }
                check(helper.level.getEntity(fired.uuid) === fired) { "Breath must be spawned in the level" }
                check(sounds.size == 1) { "Expected one launch sound packet, got ${sounds.size}" }
                val sound = sounds.single()
                check(sound.source == SoundSource.HOSTILE) { "Launch sound must use the hostile category" }
                check(sound.volume == 1.0f && sound.pitch in 0.9f..1.2f) { "Unexpected launch volume or pitch" }
            } else {
                check(breath == null) { "RED phase must not fire a breath" }
                check(sounds.isEmpty()) { "A rejected breath must not send a launch sound packet" }
            }
        } finally {
            breath?.discard()
            boss.discard()
            players.remove(player)
            player.discard()
            channel.finishAndReleaseAll()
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
