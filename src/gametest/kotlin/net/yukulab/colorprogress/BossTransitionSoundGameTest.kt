package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import com.mojang.serialization.JsonOps
import io.netty.channel.embedded.EmbeddedChannel
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket
import net.minecraft.server.level.ClientInformation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.projectile.arrow.Arrow
import net.minecraft.world.level.GameType
import net.minecraft.world.level.storage.ServerLevelData
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import java.util.UUID

class BossTransitionSoundGameTest {
    @GameTest
    fun orderedCuesReachBothListenersAndResumeAfterReload(helper: GameTestHelper) = helper.whenBossArenaReady {
        val server = helper.level.server
        val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
        val storage = server.overworld().dataStorage
        val original = BossFightState.get(server)
        var state = BossFightState().apply { bossContentUnlocked = true }
        val clock = server.overworld().levelData as ServerLevelData
        val previousTime = clock.gameTime
        val previousEntities = arena.allEntities.map { it.uuid }.toSet()
        val listeners = (0..1).map { index ->
            val player = ServerPlayer(server, arena, GameProfile(UUID.randomUUID(), "listener$index"), ClientInformation.createDefault())
            val connection = Connection(PacketFlow.SERVERBOUND)
            val channel = EmbeddedChannel(connection)
            player.connection = ServerGamePacketListenerImpl(
                server,
                connection,
                player,
                CommonListenerCookie.createInitial(player.gameProfile, false),
            )
            player.setGameMode(GameType.SURVIVAL)
            // Deliberately beyond positional sound range; both must hear every cue.
            player.setPos(index * 200.0, 2.0, 0.0)
            arena.addNewPlayer(player)
            player.connection.handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket())
            player to channel
        }
        try {
            storage.set(BossFightState.TYPE, state)
            BossFightController.start(server)
            val boss = arena.allEntities.filterIsInstance<GontaroEntity>().single()
            fun expect(sound: String?, pitch: Float = 1f) {
                listeners.forEachIndexed { index, (player, channel) ->
                    val packets = receivedSounds(channel)
                    if (sound == null) {
                        check(packets.isEmpty()) { "Unexpected cue at listener $index: $packets" }
                    } else {
                        check(packets.size == 1) { "Listener $index expected exactly one $sound, got $packets" }
                        val packet = packets.single()
                        check(packet.sound.unwrapKey().orElseThrow().identifier().toString() == "minecraft:$sound")
                        check(packet.pitch == pitch && packet.volume == 1f)
                        check(packet.x == player.x && packet.z == player.z)
                        println("Boss transition listener=$index tick=${clock.gameTime} sound=$sound pitch=${packet.pitch}")
                    }
                }
            }
            expect(null)
            state.summonAliveIds.mapNotNull(arena::getEntity).forEach { it.discard() }
            BossFightController.tick(server)
            check(!boss.isBarrierActive())
            expect("block.glass.break", 0.7f)
            BossFightController.tick(server)
            expect(null)
            val arrow = Arrow(EntityTypes.ARROW, arena)
            check(boss.hurtServer(arena, boss.damageSources().arrow(arrow, null), 40f))
            val start = state.transitionStartTick
            expect("block.portal.trigger", 0.8f)
            check(boss.isBarrierActive() && state.currentPhase == 1 && state.summonAliveIds.isEmpty())
            clock.setGameTime(start + BossFightController.SKY_REVEAL_TICKS)
            BossFightController.tick(server)
            check(state.currentPhase == 2 && boss.getSyncedPhase() == 2 && state.summonAliveIds.isEmpty())
            expect(null)
            // Saving after the reveal must not increment the phase again or replay the portal.
            state = BossFightState.CODEC.parse(
                JsonOps.INSTANCE,
                BossFightState.CODEC.encodeStart(JsonOps.INSTANCE, state).getOrThrow(),
            ).getOrThrow()
            storage.set(BossFightState.TYPE, state)
            clock.setGameTime(start + BossFightController.THUNDER_TICKS)
            BossFightController.tick(server)
            check(state.currentPhase == 2 && state.summonAliveIds.isEmpty() && boss.isBarrierActive())
            expect("entity.lightning_bolt.thunder")
            BossFightController.tick(server)
            expect(null)
            clock.setGameTime(start + BossFightController.TRANSITION_TICKS)
            BossFightController.tick(server)
            check(
                state.transitionStage == 0 && state.summonAliveIds.size == 8 &&
                    state.phaseStartTick == start + BossFightController.TRANSITION_TICKS,
            )
            expect(null)
        } finally {
            arena.allEntities.toList().filter { it.uuid !in previousEntities }.forEach { it.discard() }
            listeners.forEach { (player, channel) ->
                player.discard()
                channel.finishAndReleaseAll()
            }
            storage.set(BossFightState.TYPE, original)
            clock.setGameTime(previousTime)
        }
        helper.succeed()
    }

    private fun receivedSounds(channel: EmbeddedChannel): List<ClientboundSoundPacket> {
        channel.runPendingTasks()
        val result = mutableListOf<ClientboundSoundPacket>()
        while (true) {
            val packet = channel.readOutbound<Any>() ?: break
            if (packet is ClientboundSoundPacket) result += packet
        }
        return result
    }
}
