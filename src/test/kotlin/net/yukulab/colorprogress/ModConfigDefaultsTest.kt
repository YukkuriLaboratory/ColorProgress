package net.yukulab.colorprogress

import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModConfigDefaultsTest {
    @Test
    fun `defaults cover all colors bosses exemptions and restrictions`() {
        val config = ModConfig()

        assertEquals(DyeColor.entries.map(DyeColor::getName).toSet(), config.requiredTypesPerColor.keys)
        assertTrue(config.requiredTypesPerColor.values.all { it == 16 })
        assertEquals("black", config.bossColors["minecraft:wither"])
        assertEquals("purple", config.bossColors["minecraft:ender_dragon"])
        assertEquals(listOf("colorprogress:altar"), config.craftingExemptRecipes)

        with(config.restrictions) {
            assertTrue(crafting)
            assertTrue(blockInteraction)
            assertTrue(tool)
            assertTrue(attack)
            assertTrue(consumeUse)
            assertTrue(equip)
            assertTrue(fuel)
            assertTrue(enchant)
            assertTrue(trade)
            assertTrue(piglin)
            assertTrue(bossDamage)
        }
    }
}
