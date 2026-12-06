package net.yukulab.colorprogress.item

import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.level.Level
import net.yukulab.colorprogress.entity.ColorBrushEffectEntity
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.registry.ModEntities
import net.yukulab.colorprogress.state.ColorProgressState

class ColorBrushItem(properties: Properties) : Item(properties) {
    override fun use(level: Level, player: Player, hand: InteractionHand): InteractionResult {
        if (level is ServerLevel) {
            val effect = ColorBrushEffectEntity(ModEntities.COLOR_BRUSH_EFFECT, level)
            effect.setPos(player.position())
            if (!level.addFreshEntity(effect)) return InteractionResult.FAIL
            player.getItemInHand(hand).shrink(1)
            // The brush ends the forced grayscale of the whole world; nothing switches it on again by itself.
            val state = ColorProgressState.get(level.server)
            if (state.grayscaleForced) {
                state.setGrayscaleForced(false)
                UnlockSync.broadcast(level.server, state.unlockedMask(), state.counts())
            }
        }
        return InteractionResult.SUCCESS
    }
}
