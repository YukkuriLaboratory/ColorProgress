package net.yukulab.colorprogress.restriction

import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState

object RestrictionHooks {
    @JvmStatic
    fun isUsable(level: Level, stack: ItemStack, categoryName: String): Boolean =
        RestrictionManager.isUsable(level, stack, RestrictionCategory.valueOf(categoryName))

    @JvmStatic
    fun isBlockInteractable(level: Level, state: BlockState): Boolean = RestrictionManager.isBlockInteractable(level, state)

    @JvmStatic
    fun formatColorName(color: DyeColor): String = color.getName()

    @JvmStatic
    fun bossColorFor(entityId: String): String? =
        runCatching { Identifier.parse(entityId) }.getOrNull()?.let(EventHooks::bossColorFor)?.getName()
}
