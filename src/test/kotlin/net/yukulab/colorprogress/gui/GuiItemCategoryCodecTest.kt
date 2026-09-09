package net.yukulab.colorprogress.gui

import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GuiItemCategoryCodecTest {
    @Test
    fun `encodes every dye color as ordinal plus one`() {
        DyeColor.entries.forEach { color ->
            assertEquals(color.ordinal + 1, GuiItemCategoryCodec.encode(color))
        }
    }

    @Test
    fun `none is zero`() {
        assertEquals(0, GuiItemCategoryCodec.NONE)
    }

    @Test
    fun `encodes vertex color with category in red channel`() {
        DyeColor.entries.forEach { color ->
            val expected: Int = (0xFF shl 24) or (GuiItemCategoryCodec.encode(color) shl 16)
            assertEquals(
                expected,
                GuiItemCategoryCodec.vertexColor(color),
            )
        }
    }

    @Test
    fun `decodes only valid category codes`() {
        assertNull(GuiItemCategoryCodec.decode(0))
        assertNull(GuiItemCategoryCodec.decode(17))
    }

    @Test
    fun `decode round trips every dye color`() {
        DyeColor.entries.forEach { color ->
            assertEquals(color, GuiItemCategoryCodec.decode(GuiItemCategoryCodec.encode(color)))
        }
    }

    @Test
    fun `valid category codes decode to distinct colors`() {
        val decoded = (1..16).mapNotNull(GuiItemCategoryCodec::decode)

        assertEquals(16, decoded.size)
        assertTrue(decoded.distinct().size == decoded.size)
    }
}
