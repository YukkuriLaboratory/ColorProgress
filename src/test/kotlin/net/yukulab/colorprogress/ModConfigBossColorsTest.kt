package net.yukulab.colorprogress

import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ModConfigBossColorsTest {
    @Test
    fun `valid boss color entries parse into identifiers and dye colors`() {
        val config = ModConfig()

        val entries = config.bossColorEntries()

        assertEquals(
            listOf(
                Identifier.parse("minecraft:wither") to DyeColor.BLACK,
                Identifier.parse("minecraft:ender_dragon") to DyeColor.PURPLE,
            ),
            entries,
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
