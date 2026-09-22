package net.yukulab.colorprogress.boss

import net.minecraft.core.registries.Registries
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.monster.Vex
import net.minecraft.world.entity.monster.illager.Illusioner
import net.minecraft.world.entity.monster.illager.Pillager
import net.minecraft.world.entity.monster.illager.Vindicator
import net.minecraft.world.entity.monster.piglin.AbstractPiglin
import net.minecraft.world.entity.monster.piglin.PiglinBrute
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton
import net.minecraft.world.entity.monster.zombie.Drowned
import net.minecraft.world.entity.monster.zombie.Zombie
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.Enchantments

/** Encounter equipment is deterministic and cannot become additional combat loot. */
object BossSummonEquipment {
    private val armor = mapOf(
        EquipmentSlot.HEAD to Items.DIAMOND_HELMET,
        EquipmentSlot.CHEST to Items.DIAMOND_CHESTPLATE,
        EquipmentSlot.LEGS to Items.DIAMOND_LEGGINGS,
        EquipmentSlot.FEET to Items.DIAMOND_BOOTS,
    )

    fun apply(mob: Mob, arena: ServerLevel) {
        val weapon = when (mob) {
            is Drowned -> Items.TRIDENT
            is ZombifiedPiglin -> Items.GOLDEN_SWORD
            is Zombie -> Items.DIAMOND_SWORD
            is WitherSkeleton -> Items.STONE_SWORD
            is AbstractSkeleton -> Items.BOW
            is PiglinBrute -> Items.GOLDEN_AXE
            is AbstractPiglin -> Items.GOLDEN_SWORD
            is Vindicator -> Items.IRON_AXE
            is Pillager -> Items.CROSSBOW
            is Illusioner -> Items.BOW
            is Vex -> Items.IRON_SWORD
            else -> null
        }
        weapon?.let { equipWeapon(mob, it) }
        if (mob is Zombie || mob is AbstractSkeleton || mob is AbstractPiglin) {
            val protection = arena.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION)
            armor.forEach { (slot, item) ->
                val stack = ItemStack(item)
                stack.enchant(protection, 2)
                mob.setItemSlot(slot, stack)
                mob.setDropChance(slot, 0f)
            }
        }
    }

    fun equipWeapon(mob: Mob, item: Item) {
        mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack(item))
        mob.setDropChance(EquipmentSlot.MAINHAND, 0f)
    }
}
