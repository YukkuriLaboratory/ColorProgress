package net.yukulab.colorprogress.state

import me.shedaniel.autoconfig.AutoConfig
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.ModConfig

sealed interface OfferResult {
    val color: DyeColor

    data class AlreadyUnlocked(override val color: DyeColor) : OfferResult

    data class AlreadyOffered(override val color: DyeColor) : OfferResult

    data class Accepted(override val color: DyeColor, val count: Int, val required: Int) : OfferResult

    data class Unlocked(override val color: DyeColor, val count: Int, val required: Int) : OfferResult
}

object UnlockManager {
    fun offer(
        state: ColorProgressState,
        player: ServerPlayer?,
        itemId: Identifier,
        color: DyeColor,
        required: Int,
        name: Component? = null,
        tint: Int? = null,
    ): OfferResult {
        if (isUnlocked(state, color)) {
            return OfferResult.AlreadyUnlocked(color)
        }
        if (!state.addOffered(color, itemId, name, tint)) {
            return OfferResult.AlreadyOffered(color)
        }

        val count = state.offered.getValue(color).size
        return if (count >= required) {
            state.unlock(color)
            OfferResult.Unlocked(color, count, required)
        } else {
            OfferResult.Accepted(color, count, required)
        }
    }

    fun isUnlocked(state: ColorProgressState, color: DyeColor): Boolean = color in state.unlocked

    fun requiredFor(color: DyeColor): Int = AutoConfig
        .getConfigHolder(ModConfig::class.java)
        .config.requiredTypesFor(color)
}
