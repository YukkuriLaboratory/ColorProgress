package net.yukulab.colorprogress.altar

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState

/**
 * The first player to join a world receives its one altar item; nobody else ever does.
 *
 * The decision is persisted in [ColorProgressState.starterAltarGranted] by the same call that hands the item over, so
 * two players joining in the same tick still share exactly one altar. A world that already recorded an altar or a gate
 * (an older save) never gets one: only these three recorded positions are looked at, no region is scanned.
 */
object StarterAltar {
    fun register() {
        ServerPlayConnectionEvents.JOIN.register { handler, _, server -> grantIfFirst(handler.player, server) }
    }

    fun grantIfFirst(player: ServerPlayer, server: MinecraftServer): Boolean {
        val progress = ColorProgressState.get(server)
        if (progress.starterAltarGranted) return false
        val boss = BossFightState.get(server)
        val alreadyBuilt = progress.altarPos != null || boss.entryPortalPos != null || boss.exitPortalPos != null
        progress.markStarterAltarGranted()
        if (alreadyBuilt) return false
        val altar = ItemStack(ModBlocks.ALTAR_ITEM)
        // Inventory.add empties the stack of a player with infinite materials (creative) even when nothing fits, so a full
        // inventory must be detected beforehand and never reach add.
        val fits = player.inventory.getSlotWithRemainingSpace(altar) >= 0 || player.inventory.freeSlot >= 0
        if (fits) player.inventory.add(altar)
        if (!altar.isEmpty) player.spawnAtLocation(player.level(), altar)
        return true
    }
}
