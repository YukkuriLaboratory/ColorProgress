package net.yukulab.colorprogress.restriction

import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack

/**
 * Items that launch a projectile from a plain right click and must stay usable inside the boss arena even
 * while the cursor is pointing at a block.
 *
 * Membership is data driven through the `colorprogress:arena_throwables` item tag instead of
 * `ProjectileItem`: that interface also covers fire charges, firework rockets and arrows, whose `useOn`
 * places fire / launches from the clicked block or simply is not a throw, while `EnderpearlItem` is not a
 * `ProjectileItem` at all. The tag lets modded throwables be added by a datapack.
 */
object ArenaThrowables {
    val TAG: TagKey<Item> = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("colorprogress", "arena_throwables"))

    fun isThrowable(stack: ItemStack): Boolean = !stack.isEmpty && stack.item !is BlockItem && stack.`is`(TAG)
}
