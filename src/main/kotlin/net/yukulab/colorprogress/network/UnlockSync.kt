package net.yukulab.colorprogress.network

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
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
        ServerPlayNetworking.send(
            player,
            UnlockStateS2CPayload(mask, counts, requiredCounts(), offered(server), BossFightState.get(server).bossContentUnlocked),
        )
    }

    fun broadcast(server: MinecraftServer, mask: Int, counts: List<Int>) {
        val payload = UnlockStateS2CPayload(mask, counts, requiredCounts(), offered(server), BossFightState.get(server).bossContentUnlocked)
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
        return DyeColor.entries.map { config.requiredTypesPerColor[it.getName()] ?: DEFAULT_REQUIRED }
    }

    private fun offered(server: MinecraftServer): List<List<Identifier>> {
        val offered = ColorProgressState.get(server).offered
        return DyeColor.entries.map { offered[it]?.toList() ?: emptyList() }
    }

    private const val DEFAULT_REQUIRED = 16
}
