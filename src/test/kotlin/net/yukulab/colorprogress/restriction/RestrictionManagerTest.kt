package net.yukulab.colorprogress.restriction

import net.minecraft.SharedConstants
import net.minecraft.core.component.DataComponentMap
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.yukulab.colorprogress.ModConfig
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class RestrictionManagerTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
            Items.DIAMOND.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY)
        }
    }

    @Test
    fun `disabled category keeps a locked stack usable`() {
        val stack = ItemStack(Items.DIAMOND)

        assertTrue(RestrictionManager.isUsable(stack, categoryEnabled = false, colorUnlocked = false))
    }

    @Test
    fun `enabled category rejects a locked non-empty stack`() {
        val stack = ItemStack(Items.DIAMOND)

        assertFalse(RestrictionManager.isUsable(stack, categoryEnabled = true, colorUnlocked = false))
    }

    @Test
    fun `empty stack and unlocked color remain usable`() {
        assertTrue(RestrictionManager.isUsable(ItemStack.EMPTY, categoryEnabled = true, colorUnlocked = false))
        assertTrue(RestrictionManager.isUsable(ItemStack(Items.DIAMOND), categoryEnabled = true, colorUnlocked = true))
    }

    @Test
    fun `restriction categories resolve every config toggle`() {
        val config = ModConfig()
        config.restrictions.crafting = false
        config.restrictions.blockInteraction = false
        config.restrictions.tool = false
        config.restrictions.attack = false
        config.restrictions.consumeUse = false
        config.restrictions.equip = false
        config.restrictions.fuel = false
        config.restrictions.enchant = false
        config.restrictions.trade = false
        config.restrictions.piglin = false
        config.restrictions.bossDamage = false
        config.restrictions.endPortal = false
        config.restrictions.netherPortal = false

        RestrictionCategory.entries.forEach { category -> assertFalse(category.isEnabled(config)) }
    }
}
