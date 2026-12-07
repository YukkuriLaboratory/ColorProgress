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
        ServerPlayNetworking.send(player, payload(server, ColorProgressState.get(server), mask, counts))
    }

    private fun payload(server: MinecraftServer, state: ColorProgressState, mask: Int, counts: List<Int>) = UnlockStateS2CPayload(
        mask,
        counts,
        requiredCounts(),
        offered(state),
        BossFightState.get(server).bossContentUnlocked,
        state.grayscaleForced,
        offeredNames(state),
        offeredTints(state),
    )

    fun broadcast(server: MinecraftServer, mask: Int, counts: List<Int>) {
        val payload = payload(server, ColorProgressState.get(server), mask, counts)
        for (player in server.playerList.players) {
            ServerPlayNetworking.send(player, payload)
        }
    }

    fun init() {
        ServerPlayConnectionEvents.JOIN.register { handler, _, server ->
            ColorAssignmentSync.send(handler.player)
            ServerPlayNetworking.send(handler.player, joinPayload(server))
        }
    }

    /** The first state a joining client receives; an older save is completed before it is built. */
    fun joinPayload(server: MinecraftServer): UnlockStateS2CPayload {
        val state = ColorProgressState.get(server)
        // An older save may hold every color without the boss content: open it before the first state reaches a client.
        completeLegacyBossUnlock(server, state)
        return payload(server, state, state.unlockedMask(), state.counts())
    }

    /**
     * Saves written before the last offering opened the boss content itself can have all sixteen colors and a locked
     * boss. Only the boss content is completed; the saved grayscale setting is left as it is.
     */
    fun completeLegacyBossUnlock(server: MinecraftServer, state: ColorProgressState) {
        val boss = BossFightState.get(server)
        if (state.allColorsUnlocked() && !boss.bossContentUnlocked) boss.bossContentUnlocked = true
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
