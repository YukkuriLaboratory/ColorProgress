package net.yukulab.colorprogress.iris

import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShaderIdMapTest {
    @Test
    fun `color ids map dyes deterministically`() {
        assertEquals(20012, colorId(DyeColor.BROWN))
        assertEquals(20001, colorId(DyeColor.ORANGE))
        assertEquals(DyeColor.BROWN, dyeColorOf(20012))
        assertNull(dyeColorOf(19999))
        assertNull(dyeColorOf(20016))
        assertNull(dyeColorOf(65535))
        assertNull(dyeColorOf(ALTAR_ID))
    }

    @Test
    fun `block properties are grouped and sorted`() {
        val entries = mapOf(
            Identifier.fromNamespaceAndPath("minecraft", "copper_block") to DyeColor.ORANGE,
            Identifier.fromNamespaceAndPath("minecraft", "dirt") to DyeColor.BROWN,
            Identifier.fromNamespaceAndPath("minecraft", "oak_planks") to DyeColor.BROWN,
        )

        assertEquals(
            "block.10001=colorprogress:altar\n" +
                "layer.cutout=colorprogress:altar\n" +
                "block.20001=minecraft:copper_block\n" +
                "block.20012=minecraft:dirt minecraft:oak_planks\n",
            renderBlockProperties(entries),
        )
    }

    @Test
    fun `item properties omit altar`() {
        val entries = mapOf(
            Identifier.fromNamespaceAndPath("minecraft", "copper_block") to DyeColor.ORANGE,
            Identifier.fromNamespaceAndPath("minecraft", "dirt") to DyeColor.BROWN,
            Identifier.fromNamespaceAndPath("minecraft", "oak_planks") to DyeColor.BROWN,
        )

        assertEquals(
            "item.20001=minecraft:copper_block\n" +
                "item.20012=minecraft:dirt minecraft:oak_planks\n",
            renderItemProperties(entries),
        )
    }

    @Test
    fun `color ids do not collide with reserved values`() {
        val ids = DyeColor.entries.map(::colorId)

        assertEquals(COLOR_COUNT, ids.distinct().size)
        ids.forEach { id ->
            assertTrue(id in COLOR_ID_BASE..COLOR_ID_BASE + COLOR_COUNT - 1)
            assertNotEquals(ALTAR_ID, id)
            assertNotEquals(65535, id)
            assertNotEquals(-1, id)
        }
    }
}
