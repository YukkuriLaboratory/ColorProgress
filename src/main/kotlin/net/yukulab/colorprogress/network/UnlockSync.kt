package net.yukulab.colorprogress.network

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.network.payload.UnlockStateS2CPayload
import net.yukulab.colorprogress.state.ColorProgressState

object UnlockSync {
    fun send(player: ServerPlayer, mask: Int, counts: List<Int>) {
        val server = player.level().server
        val state = ColorProgressState.get(server)
        ServerPlayNetworking.send(
            player,
            UnlockStateS2CPayload(
                mask,
                counts,
                requiredCounts(),
                offered(state),
                BossFightState.get(server).bossContentUnlocked,
                state.grayscaleForced,
                offeredNames(state),
                offeredTints(state),
            ),
        )
    }

    fun broadcast(server: MinecraftServer, mask: Int, counts: List<Int>) {
        val state = ColorProgressState.get(server)
        val payload = UnlockStateS2CPayload(
            mask,
            counts,
            requiredCounts(),
            offered(state),
            BossFightState.get(server).bossContentUnlocked,
            state.grayscaleForced,
            offeredNames(state),
            offeredTints(state),
        )
        for (player in server.playerList.players) {
            ServerPlayNetworking.send(player, payload)
        }
    }

    fun init() {
        ServerPlayConnectionEvents.JOIN.register { handler, _, server ->
            ColorAssignmentSync.send(handler.player)
            val state = ColorProgressState.get(server)
            send(handler.player, state.unlockedMask(), state.counts())
        }
    }

    private fun requiredCounts(): List<Int> {
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        return DyeColor.entries.map { config.requiredTypesFor(it) }
    }

    private fun offered(state: ColorProgressState): List<List<Identifier>> {
        val offered = state.offered
        return DyeColor.entries.map { offered[it]?.toList() ?: emptyList() }
    }

    private fun offeredNames(state: ColorProgressState): List<Map<String, Component>> {
        val names = state.offeredNames
        return DyeColor.entries.map { color ->
            names[color].orEmpty().entries.associate { (id, name) -> id.toString() to name }
        }
    }

    private fun offeredTints(state: ColorProgressState): List<Map<String, Int>> {
        val tints = state.offeredTints
        return DyeColor.entries.map { color ->
            tints[color].orEmpty().entries.associate { (id, tint) -> id.toString() to tint }
        }
    }
}
