package net.yukulab.colorprogress

import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModConfigDefaultsTest {
    @Test
    fun `defaults cover all colors bosses exemptions shader deployment and restrictions`() {
        val config = ModConfig()

        assertEquals(640, config.gontaro.maxHealth)
        assertEquals(4, config.gontaro.summonCount)
        assertEquals(1.0, config.gontaro.guardianSummonMultiplier)
        DyeColor.entries.forEach { assertEquals(1.0, config.gontaro.phaseSummonMultipliers.multiplierFor(it)) }
        assertEquals(200, config.gontaro.breathStopTicks)
        assertEquals(200, config.gontaro.breathStopCooldownTicks)
        DyeColor.entries.forEach { assertEquals(16, config.requiredTypesFor(it)) }
        assertEquals(
            listOf(
                "minecraft:wither=black",
                "minecraft:ender_dragon=purple",
                "minecraft:evoker=gray",
                "minecraft:piglin_brute=yellow",
                "minecraft:elder_guardian=cyan",
                "minecraft:warden=green",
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
            assertTrue(endPortal)
            assertTrue(netherPortal)
        }
    }
}
