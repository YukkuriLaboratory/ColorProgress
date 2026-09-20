package net.yukulab.colorprogress

import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ModConfigBossColorsTest {
    @Test
    fun `valid boss color entries parse into identifiers and dye colors`() {
        val config = ModConfig()
        config.bossColors = mutableListOf(
            "minecraft:wither=black",
            "minecraft:ender_dragon=purple",
            "minecraft:evoker=gray",
            "minecraft:piglin_brute=yellow",
            "minecraft:elder_guardian=cyan",
            "minecraft:warden=green",
        )

        val entries = config.bossColorEntries()

        assertEquals(
            listOf(
                Identifier.parse("minecraft:wither") to DyeColor.BLACK,
                Identifier.parse("minecraft:ender_dragon") to DyeColor.PURPLE,
                Identifier.parse("minecraft:evoker") to DyeColor.GRAY,
                Identifier.parse("minecraft:piglin_brute") to DyeColor.YELLOW,
                Identifier.parse("minecraft:elder_guardian") to DyeColor.CYAN,
                Identifier.parse("minecraft:warden") to DyeColor.GREEN,
            ),
            entries,
        )
    }

    @Test
    fun `default boss colors cover all six spec bosses`() {
        assertEquals(
            listOf(
                Identifier.parse("minecraft:wither") to DyeColor.BLACK,
                Identifier.parse("minecraft:ender_dragon") to DyeColor.PURPLE,
                Identifier.parse("minecraft:evoker") to DyeColor.GRAY,
                Identifier.parse("minecraft:piglin_brute") to DyeColor.YELLOW,
                Identifier.parse("minecraft:elder_guardian") to DyeColor.CYAN,
                Identifier.parse("minecraft:warden") to DyeColor.GREEN,
            ),
            ModConfig().bossColorEntries(),
        )
    }

    @Test
    fun `invalid boss color entries are skipped`() {
        val config = ModConfig()
        config.bossColors = mutableListOf("not-an-id=black", "minecraft:wither=chartreuse")

        val entries = config.bossColorEntries()

        assertEquals(emptyList<Pair<Identifier, DyeColor>>(), entries)
    }
}
