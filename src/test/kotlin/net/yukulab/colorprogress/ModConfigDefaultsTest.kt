package net.yukulab.colorprogress

import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModConfigDefaultsTest {
    @Test
    fun `defaults cover all colors bosses exemptions shader deployment and restrictions`() {
        val config = ModConfig()

        assertEquals(640, config.gontaro.maxHealth)
        assertEquals(4, config.gontaro.summonCount)
        assertEquals(1.0, config.gontaro.guardianSummonMultiplier)
        DyeColor.entries.forEach {
            assertEquals(if (it == DyeColor.RED) 1.0 else 4.0, config.gontaro.phaseSummonMultipliers.multiplierFor(it), "$it")
        }
        assertEquals(200, config.gontaro.breathStopTicks)
        assertEquals(200, config.gontaro.breathStopCooldownTicks)
        DyeColor.entries.zip(listOf(25, 45, 18, 15, 40, 20, 25, 25, 15, 20, 15, 10, 25, 40, 35, 25)).forEach { (color, required) ->
            assertEquals(required, config.requiredTypesFor(color), "$color")
        }
        assertEquals(
            listOf(
                "minecraft:evoker=gray",
                "minecraft:piglin_brute=yellow",
                "minecraft:elder_guardian=cyan",
                "minecraft:warden=green",
                "minecraft:wither=black",
                "minecraft:ender_dragon=purple",
            ),
            config.bossColors,
        )
        assertTrue(config.craftingExemptRecipes.isEmpty())
        assertTrue(config.autoDeployShaderpack)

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
            assertFalse(endPortal)
            assertFalse(netherPortal)
        }
    }
}
