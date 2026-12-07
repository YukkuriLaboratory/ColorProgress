package net.yukulab.colorprogress.altar

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.Level
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState

/**
 * The altar as an item. Only one altar can stand in the Overworld: it is the one the offerings and the torii belong
 * to, so its position is registered once the placement really happened on the server.
 */
class AltarBlockItem(block: AltarBlock, properties: Properties) : BlockItem(block, properties) {
    override fun place(context: BlockPlaceContext): InteractionResult {
        val level = context.level
        if (level !is ServerLevel) return super.place(context)
        val player = context.player as? ServerPlayer
        val reason = rejection(level, context.clickedPos, AltarBlock.facingFor(context))
        if (reason != null) {
            player?.let {
                it.sendOverlayMessage(Component.translatable("message.colorprogress.altar.place.$reason"))
                // The client has already taken the item and drawn the block; give both back.
                it.containerMenu.sendAllDataToRemote()
            }
            return InteractionResult.FAIL
        }
        val result = super.place(context)
        if (result.consumesAction() && level.getBlockState(context.clickedPos).`is`(ModBlocks.ALTAR)) {
            ColorProgressState.get(level.server).setAltarPos(context.clickedPos)
        }
        return result
    }

    companion object {
        /** Why the altar cannot be set up at [pos], or null when it can: `wrong_dimension`, `already_placed` or `no_room`. */
        fun rejection(level: ServerLevel, pos: BlockPos, facing: Direction): String? {
            if (level.dimension() != Level.OVERWORLD) return "wrong_dimension"
            val progress = ColorProgressState.get(level.server)
            if (progress.altarPos != null || BossFightState.get(level.server).entryPortalPos != null) return "already_placed"
            val fits = !level.isDebug && ToriiStructure.volumePositions(pos, facing).all {
                level.isInWorldBounds(it) && level.worldBorder.isWithinBounds(it)
            }
            return if (fits) null else "no_room"
        }
    }
}
