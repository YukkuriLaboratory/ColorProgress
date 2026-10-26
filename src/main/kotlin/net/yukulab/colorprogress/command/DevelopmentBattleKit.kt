package net.yukulab.colorprogress.command

import net.minecraft.core.registries.Registries
import net.minecraft.server.level.ServerPlayer
import net.minecraft.tags.EnchantmentTags
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.item.alchemy.Potions
import net.minecraft.world.item.enchantment.EnchantmentHelper

object DevelopmentBattleKit {
    fun give(player: ServerPlayer) {
        val enchantments = player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            .getOrThrow(EnchantmentTags.IN_ENCHANTING_TABLE)
        val equipment = listOf(
            Items.NETHERITE_HELMET,
            Items.NETHERITE_CHESTPLATE,
            Items.NETHERITE_LEGGINGS,
            Items.NETHERITE_BOOTS,
            Items.NETHERITE_SWORD,
            Items.BOW,
        )
        equipment.forEach { item ->
            giveStack(player, EnchantmentHelper.enchantItem(player.random, ItemStack(item), 30, enchantments.stream()))
        }
        repeat(4) { giveStack(player, ItemStack(Items.ARROW, 64)) }
        giveStack(player, ItemStack(Items.COOKED_BEEF, 64))
        giveStack(player, ItemStack(Items.GOLDEN_APPLE, 10))
        repeat(10) { giveStack(player, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.HEALING)) }
        player.containerMenu.broadcastChanges()
    }

    private fun giveStack(player: ServerPlayer, stack: ItemStack) {
        val inventory = player.inventory
        while (!stack.isEmpty) {
            val slot = inventory.getSlotWithRemainingSpace(stack).takeIf { it >= 0 } ?: inventory.freeSlot
            if (slot < 0) {
                val drop = requireNotNull(player.createItemStackToDrop(stack, false, false))
                drop.setNoPickUpDelay()
                drop.setTarget(player.uuid)
                check(player.level().addFreshEntity(drop)) { "Unable to drop development battle kit item" }
                return
            }
            val available = inventory.getMaxStackSize(stack) - inventory.getItem(slot).count
            // Bound each insertion so a full creative inventory cannot silently consume the remainder.
            inventory.add(slot, stack.split(minOf(stack.count, available)))
        }
    }
}
