package net.yukulab.colorprogress.item

import net.minecraft.core.particles.ParticleTypes
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.level.Level

class ColorBrushItem(properties: Properties) : Item(properties) {
    override fun use(level: Level, player: Player, hand: InteractionHand): InteractionResult {
        if (level is ServerLevel) {
            player.getItemInHand(hand).shrink(1)
            for (height in 1..12) {
                level.sendParticles(ParticleTypes.END_ROD, player.x, player.y + height, player.z, 20, 0.4, 0.3, 0.4, 0.15)
            }
            level.playSound(null, player.x, player.y, player.z, SoundEvents.ENDER_DRAGON_DEATH, SoundSource.PLAYERS, 1f, 1f)
        }
        return InteractionResult.SUCCESS
    }
}
