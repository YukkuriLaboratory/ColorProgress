package net.yukulab.colorprogress.network

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.yukulab.colorprogress.network.payload.UnlockStateS2CPayload
import net.yukulab.colorprogress.state.ColorProgressState

object UnlockSync {
    fun send(player: ServerPlayer, mask: Int, counts: List<Int>) {
        ServerPlayNetworking.send(player, UnlockStateS2CPayload(mask, counts))
    }

    fun broadcast(server: MinecraftServer, mask: Int, counts: List<Int>) {
        for (player in server.playerList.players) {
            send(player, mask, counts)
        }
    }

    fun init() {
        ServerPlayConnectionEvents.JOIN.register { handler, _, server ->
            val state = ColorProgressState.get(server)
            send(handler.player, state.unlockedMask(), state.counts())
        }
    }
}
