package net.yukulab.colorprogress.item

import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.level.Level
import net.yukulab.colorprogress.entity.ColorBrushEffectEntity
import net.yukulab.colorprogress.registry.ModEntities

class ColorBrushItem(properties: Properties) : Item(properties) {
    override fun use(level: Level, player: Player, hand: InteractionHand): InteractionResult {
        if (level is ServerLevel) {
            val effect = ColorBrushEffectEntity(ModEntities.COLOR_BRUSH_EFFECT, level)
            effect.setPos(player.position())
            if (!level.addFreshEntity(effect)) return InteractionResult.FAIL
            player.getItemInHand(hand).shrink(1)
            level.playSound(null, player.x, player.y, player.z, SoundEvents.ENDER_DRAGON_DEATH, SoundSource.PLAYERS, 1f, 1f)
        }
        return InteractionResult.SUCCESS
    }
}
