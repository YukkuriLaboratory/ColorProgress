package net.yukulab.colorprogress.network

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.server.MinecraftServer
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.network.payload.BossPhaseS2CPayload

object BossPhaseSync {
    private val lastSent = mutableMapOf<MinecraftServer, BossPhaseS2CPayload>()

    fun broadcast(server: MinecraftServer, phase: Int, hp: Float, transitionTicks: Int = -1) {
        val payload = BossPhaseS2CPayload(phase, hp, transitionTicks)
        server.playerList.players.forEach { ServerPlayNetworking.send(it, payload) }
        lastSent[server] = payload
    }

    private fun snapshot(server: MinecraftServer): BossPhaseS2CPayload {
        val state = BossFightState.get(server)
        val phase = if (state.bossContentUnlocked && !state.fightActive &&
            !state.defeatedOnce
        ) {
            BossPhase.BLACK.number
        } else {
            state.currentPhase
        }
        val remainingHp = if (state.fightActive) (40f - state.phaseCumulativeDamage).coerceAtLeast(0f) else 0f
        val transition = if (state.fightActive && state.transitionStage > 0) {
            (server.overworld().gameTime - state.transitionStartTick).coerceIn(
                0L,
                BossFightController.TRANSITION_TICKS.toLong(),
            ).toInt()
        } else {
            -1
        }
        return BossPhaseS2CPayload(phase, remainingHp, transition)
    }

    fun init() {
        ServerPlayConnectionEvents.JOIN.register { handler, _, server ->
            ServerPlayNetworking.send(handler.player, snapshot(server))
        }
        ServerEntityEvents.ENTITY_LOAD.register { entity, level ->
            if (entity is GontaroEntity && ModBossDimension.isArena(level)) {
                val payload = snapshot(level.server)
                broadcast(level.server, payload.phase, payload.hp, payload.transitionTicks)
            }
        }
        // SavedData remains authoritative until the encounter FSM calls broadcast directly.
        ServerTickEvents.END_SERVER_TICK.register { server ->
            val payload = snapshot(server)
            if (payload != lastSent[server]) broadcast(server, payload.phase, payload.hp, payload.transitionTicks)
        }
        ServerLifecycleEvents.SERVER_STOPPED.register { server -> lastSent.remove(server) }
    }
}
