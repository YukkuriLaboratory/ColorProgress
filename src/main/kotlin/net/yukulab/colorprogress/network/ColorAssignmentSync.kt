package net.yukulab.colorprogress.network

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.network.payload.ColorAssignmentsS2CPayload

object ColorAssignmentSync {
    fun send(player: ServerPlayer) {
        ServerPlayNetworking.send(player, snapshot())
    }

    fun broadcast(server: MinecraftServer) {
        val payload = snapshot()
        for (player in server.playerList.players) {
            ServerPlayNetworking.send(player, payload)
        }
    }

    private fun snapshot() = ColorAssignmentsS2CPayload(ColorOverrides.entries().map { (id, color) -> id to color.ordinal })
}
