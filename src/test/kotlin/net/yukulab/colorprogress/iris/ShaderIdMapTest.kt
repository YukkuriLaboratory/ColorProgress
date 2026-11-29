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
    fun `end surfaces get an id range of their own after the color ids`() {
        val portal = Identifier.withDefaultNamespace("end_portal")
        val gateway = Identifier.withDefaultNamespace("end_gateway")
        val entries = mapOf(Identifier.withDefaultNamespace("obsidian") to DyeColor.BLACK)

        assertEquals(50015, endSurfaceId(portal, DyeColor.BLACK))
        assertEquals(50115, endSurfaceId(gateway, DyeColor.BLACK))
        assertEquals(50000, endSurfaceId(portal, DyeColor.WHITE))
        assertEquals(
            "block.10001=colorprogress:altar\n" +
                "layer.cutout=colorprogress:altar\n" +
                "block.20015=minecraft:obsidian\n" +
                "block.50003=minecraft:end_portal\n" +
                "block.50115=minecraft:end_gateway\n",
            renderBlockProperties(entries, endSurfaces = mapOf(gateway to DyeColor.BLACK, portal to DyeColor.LIGHT_BLUE)),
        )
        assertEquals(setOf(portal, gateway), END_SURFACE_BLOCK_IDS)
    }

    @Test
    fun `end surface ids do not collide with the other id ranges`() {
        val ids = DyeColor.entries.flatMap {
            listOf(
                endSurfaceId(Identifier.withDefaultNamespace("end_portal"), it),
                endSurfaceId(Identifier.withDefaultNamespace("end_gateway"), it),
            )
        }
        val others = DyeColor.entries.flatMap { listOf(colorId(it), entityColorId(it)) } + ALTAR_ID + listOf(30001, 30002, 30003, 65535, -1)

        assertEquals(2 * COLOR_COUNT, ids.distinct().size)
        assertTrue(ids.none { it in others })
        assertTrue(ids.all { it in 50000..50015 || it in 50100..50115 })
        assertNull(dyeColorOf(endSurfaceId(Identifier.withDefaultNamespace("end_portal"), DyeColor.BLACK)))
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
