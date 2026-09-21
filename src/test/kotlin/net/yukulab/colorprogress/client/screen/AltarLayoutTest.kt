package net.yukulab.colorprogress.client.screen

import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.world.entity.EntityEquipment
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.altar.AltarMenu
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import javax.imageio.ImageIO

class AltarLayoutTest {
    @Test
    fun `approved arc and centered inventory coordinates`() {
        val expected =
            mapOf(
                DyeColor.LIGHT_BLUE to (96 to 14),
                DyeColor.WHITE to (64 to 24),
                DyeColor.GRAY to (128 to 24),
                DyeColor.CYAN to (21 to 36),
                DyeColor.LIGHT_GRAY to (171 to 36),
                DyeColor.PURPLE to (49 to 46),
                DyeColor.GREEN to (143 to 46),
                DyeColor.RED to (96 to 39),
                DyeColor.YELLOW to (16 to 71),
                DyeColor.BLACK to (42 to 81),
                DyeColor.ORANGE to (150 to 81),
                DyeColor.BLUE to (176 to 71),
                DyeColor.MAGENTA to (8 to 106),
                DyeColor.LIME to (47 to 116),
                DyeColor.BROWN to (145 to 116),
                DyeColor.PINK to (184 to 106),
            )
        assertEquals(DyeColor.entries.toSet(), AltarLayout.PEDESTALS.keys)
        assertEquals(expected, AltarLayout.PEDESTALS.mapValues { (_, point) -> point.x to point.y })
        assertEquals(27, AltarLayout.INVENTORY_X)
        assertEquals(AltarLayout.INVENTORY_X, AltarLayout.PANEL_WIDTH - AltarLayout.INVENTORY_X - 9 * AltarLayout.SLOT_PITCH)
        assertEquals(AltarLayout.Rect(97, 67, 20, 8), AltarLayout.COLOR_NAME_ZONE)
        assertEquals(67, AltarLayout.COLOR_NAME_Y)
    }

    @Test
    fun `plaque metrics center columns and minimally lift long names`() {
        assertEquals(AltarLayout.Rect(101, 64, 14, 30), AltarLayout.plaqueRect(1, 3, 6))
        assertEquals(AltarLayout.Rect(97, 49, 22, 46), AltarLayout.plaqueRect(2, 5, 6))
        assertEquals(AltarLayout.Rect(98, 64, 20, 30), AltarLayout.plaqueRect(1, 3, 12))
    }

    @Test
    fun `vertical columns preserve words and wrap long names at the derived row limit`() {
        assertEquals(listOf("red"), AltarLayout.verticalColumns("red"))
        assertEquals(listOf("light", "blue"), AltarLayout.verticalColumns("light blue"))
        assertEquals(listOf("light", "blue"), AltarLayout.verticalColumns(" \tlight\n\r blue  "))
        assertEquals(listOf("abcdefghijk", "l"), AltarLayout.verticalColumns("abcdefghijkl"))
        assertEquals(listOf("abcdefghijk", "lmn"), AltarLayout.verticalColumns("abcdefghijklmn"))
        for (name in listOf("", "   ", "\t\r\n")) assertEquals(emptyList<String>(), AltarLayout.verticalColumns(name))
        val maxRows = AltarLayout.MAX_GLYPH_ROWS
        assertTrue(maxRows * AltarLayout.GLYPH_STEP + 2 * AltarLayout.PLAQUE_PADDING <= AltarLayout.INPUT_BACKING.y)
        assertTrue((maxRows + 1) * AltarLayout.GLYPH_STEP + 2 * AltarLayout.PLAQUE_PADDING > AltarLayout.INPUT_BACKING.y)
    }

    @Test
    fun `generated plaques stay within panel and never intersect protected regions`() {
        val protected = listOf(
            AltarLayout.INPUT_BACKING,
            AltarLayout.SANPOU,
            AltarLayout.OFFER_BUTTON,
            AltarLayout.Rect(AltarLayout.INVENTORY_X, AltarLayout.INVENTORY_LABEL_Y - 9, 80, 9),
        )
        val names = listOf(
            "red" to 6,
            "light blue" to 6,
            "magenta" to 6,
            "abcdefghijkl" to 6,
            "abcdefghijklmn" to 6,
            "薄".repeat(AltarLayout.MAX_GLYPH_ROWS) to 12,
            "薄灰色" to 12,
        )
        for ((name, glyphWidth) in names) {
            val columns = AltarLayout.verticalColumns(name)
            assertEquals(name.replace(" ", ""), columns.joinToString(""))
            assertTrue(columns.all { it.length in 1..AltarLayout.MAX_GLYPH_ROWS })
            val plaque = AltarLayout.plaqueRect(columns.size, columns.maxOf { it.length }, glyphWidth)
            withinPanel(plaque)
            assertTrue(plaque.y >= 0 && plaque.bottom <= AltarLayout.INPUT_BACKING.y, "$name: $plaque")
            assertEquals(108, plaque.x + plaque.width / 2)
            protected.forEach { disjoint(plaque, it) }
            println("Altar plaque contract name=$name columns=$columns rect=$plaque protected overlaps=0")
        }
    }

    @Test
    fun `width capped columns retain leading content and avoid protected regions`() {
        val protected = listOf(
            AltarLayout.INPUT_BACKING,
            AltarLayout.SANPOU,
            AltarLayout.OFFER_BUTTON,
            AltarLayout.Rect(AltarLayout.INVENTORY_X, AltarLayout.INVENTORY_LABEL_Y - 9, 80, 9),
        )
        val cases = listOf(
            Triple("a".repeat(27 * AltarLayout.MAX_GLYPH_ROWS), 6, 26),
            Triple("薄".repeat(16 * AltarLayout.MAX_GLYPH_ROWS), 12, 15),
            Triple((1..30).joinToString(" ") { "word$it" }, 6, 26),
        )
        for ((name, glyphWidth, expectedLimit) in cases) {
            val allColumns = AltarLayout.verticalColumns(name)
            val columns = AltarLayout.capColumns(allColumns, glyphWidth)
            assertEquals(expectedLimit, AltarLayout.maxColumns(glyphWidth))
            assertEquals(allColumns.take(expectedLimit), columns)
            assertEquals(columns, AltarLayout.capColumns(allColumns, glyphWidth))
            val plaque = AltarLayout.plaqueRect(columns.size, columns.maxOf { it.length }, glyphWidth)
            withinPanel(plaque)
            assertTrue(plaque.x >= 0 && plaque.right <= AltarLayout.PANEL_WIDTH)
            protected.forEach { disjoint(plaque, it) }
            println("Altar capped boundary gw=$glyphWidth columns=${allColumns.size}->${columns.size} rect=$plaque protected overlaps=0")
        }
        assertEquals(listOf("red"), AltarLayout.capColumns(listOf("red"), 6))
        assertEquals(emptyList<String>(), AltarLayout.capColumns(emptyList(), 6))
        assertEquals(emptyList<String>(), AltarLayout.capColumns(listOf("red"), AltarLayout.PANEL_WIDTH))
    }

    @Test
    fun `plaque rejects columns outside horizontal or vertical bounds`() {
        assertThrows(IllegalArgumentException::class.java) { AltarLayout.plaqueRect(27, 3, 6) }
        assertThrows(IllegalArgumentException::class.java) { AltarLayout.plaqueRect(16, 3, 12) }
        assertThrows(IllegalArgumentException::class.java) { AltarLayout.plaqueRect(1, AltarLayout.MAX_GLYPH_ROWS + 1, 6) }
    }

    @Test
    fun `overlapping transparent hitbox margins belong to crest colors`() {
        assertEquals(DyeColor.WHITE.ordinal, AltarLayout.pedestalIndexAt(68, 47))
        assertEquals(DyeColor.GRAY.ordinal, AltarLayout.pedestalIndexAt(147, 47))
    }

    @Test
    fun `real sprite alpha masks do not collide`() {
        val pedestal = mask("ui_daiza0") + mask("ui_daiza1")
        val torii = Sprite(
            "TORII",
            null,
            Kind.TORII,
            translate(mask("ui_torii"), AltarLayout.Point(AltarLayout.TORII.x, AltarLayout.TORII.y)),
        )
        val sprites = DyeColor.entries.flatMap { color ->
            listOf(
                Sprite("${color.name} pedestal", color, Kind.PEDESTAL, translate(pedestal, AltarLayout.PEDESTALS.getValue(color))),
                Sprite(
                    "${color.name} fire",
                    color,
                    Kind.FIRE,
                    translate(mask("fox_fire_${color.getName()}"), AltarLayout.fireAnchor(color)),
                ),
            )
        } + torii
        sprites.filter { it.color == DyeColor.RED }.forEach {
            println("Altar mask ${it.name} / TORII intentional overlap=${it.pixels.intersect(torii.pixels).size}")
        }
        for ((index, first) in sprites.withIndex()) {
            for (second in sprites.drop(index + 1)) {
                if (intentionalOverlap(first, second)) continue
                val overlap = first.pixels.intersect(second.pixels)
                assertTrue(overlap.isEmpty(), "${first.name} / ${second.name}: ${overlap.size} occupied pixels $overlap")
            }
        }
    }

    private enum class Kind { PEDESTAL, FIRE, TORII }

    private data class Sprite(val name: String, val color: DyeColor?, val kind: Kind, val pixels: Set<Pair<Int, Int>>)

    private fun intentionalOverlap(first: Sprite, second: Sprite): Boolean {
        val sameColorLayers = first.color != null && first.color == second.color &&
            setOf(first.kind, second.kind) == setOf(Kind.PEDESTAL, Kind.FIRE)
        fun redOnTorii(layer: Sprite, gate: Sprite): Boolean = layer.color == DyeColor.RED &&
            (layer.kind == Kind.PEDESTAL || layer.kind == Kind.FIRE) && gate.kind == Kind.TORII
        return sameColorLayers || redOnTorii(first, second) || redOnTorii(second, first)
    }

    private fun mask(name: String): Set<Pair<Int, Int>> {
        val image = checkNotNull(javaClass.getResourceAsStream("/assets/colorprogress/textures/gui/$name.png"))
            .use { checkNotNull(ImageIO.read(it)) }
        return buildSet {
            for (y in 0 until image.height) {
                for (x in 0 until image.width) {
                    if (image.getRGB(x, y) ushr 24 > 0) add(x to y)
                }
            }
        }
    }

    private fun translate(mask: Set<Pair<Int, Int>>, origin: AltarLayout.Point): Set<Pair<Int, Int>> =
        mask.mapTo(mutableSetOf()) { (x, y) -> x + origin.x to y + origin.y }

    @Test
    fun `menu slot coordinates match client layout`() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        val inventory = Inventory::class.java.getConstructor(Player::class.java, EntityEquipment::class.java)
            .newInstance(null, EntityEquipment())
        val menu = AltarMenu(1, inventory)
        val expected = listOf(AltarLayout.INPUT_SLOT) + (AltarLayout.INVENTORY_ROWS + AltarLayout.HOTBAR_Y).flatMap { y ->
            (0 until 9).map { AltarLayout.inventorySlot(it, y) }
        }
        assertEquals(expected.map { it.x to it.y }, menu.slots.map { it.x to it.y })
    }

    @Test
    fun `sixteen pedestal hit boundaries are half open and uniquely owned`() {
        assertEquals(16, AltarLayout.PEDESTALS.size)
        for (color in DyeColor.entries) {
            val rect = AltarLayout.pedestalRect(color)
            val center = (rect.x + rect.width / 2) to (rect.y + rect.height / 2)
            assertEquals(color.ordinal, AltarLayout.pedestalIndexAt(center.first, center.second))
            assertFalse(rect.contains(rect.right, rect.y))
            assertFalse(rect.contains(rect.x, rect.bottom))
            assertEquals(
                AltarLayout.Point(rect.x + AltarLayout.FIRE_OFFSET_X, rect.y + AltarLayout.FIRE_OFFSET_Y),
                AltarLayout.fireAnchor(color),
            )
        }
        assertNull(AltarLayout.pedestalIndexAt(-1, -1))
        assertNull(AltarLayout.pedestalIndexAt(AltarLayout.INPUT_SLOT.x, AltarLayout.INPUT_SLOT.y))
        assertNull(AltarLayout.pedestalIndexAt(AltarLayout.PANEL_WIDTH, AltarLayout.PANEL_HEIGHT))
    }

    @Test
    fun `slot and sanpou are centered on torii opening and inventory fits panel`() {
        assertEquals(216, AltarLayout.PANEL_WIDTH)
        assertTrue(AltarLayout.PANEL_HEIGHT <= 240)
        assertEquals(AltarLayout.PANEL_WIDTH / 2, AltarLayout.TORII.x + AltarLayout.TORII.width / 2)
        assertEquals(AltarLayout.PANEL_WIDTH / 2, AltarLayout.INPUT_SLOT.x + AltarLayout.INPUT_SLOT.width / 2)
        assertEquals(AltarLayout.PANEL_WIDTH / 2, AltarLayout.SANPOU.x + AltarLayout.SANPOU.width / 2)
        assertEquals(AltarLayout.INPUT_SLOT.x - 1, AltarLayout.INPUT_BACKING.x)
        assertEquals(AltarLayout.INPUT_SLOT.y - 1, AltarLayout.INPUT_BACKING.y)
        assertTrue(AltarLayout.INVENTORY_ROWS.first() >= AltarLayout.INVENTORY_LABEL_Y)
        assertTrue(AltarLayout.HOTBAR_Y >= AltarLayout.INVENTORY_ROWS.last() + AltarLayout.SLOT_PITCH)
        for (y in AltarLayout.INVENTORY_ROWS + AltarLayout.HOTBAR_Y) {
            for (column in 0 until 9) withinPanel(AltarLayout.inventorySlot(column, y))
        }
    }

    @Test
    fun `fires and label never contaminate neighboring decorations`() {
        val label = AltarLayout.Rect(AltarLayout.INVENTORY_X, AltarLayout.INVENTORY_LABEL_Y - 9, 80, 9)
        val decorations = listOf(AltarLayout.COLOR_NAME_ZONE, AltarLayout.OFFER_BUTTON, AltarLayout.CHASE_BUTTON)
        for (rect in decorations + listOf(
            AltarLayout.TORII,
            AltarLayout.SANPOU,
            AltarLayout.INPUT_BACKING,
            AltarLayout.OVERLAY,
        )) {
            withinPanel(rect)
        }
        for (color in DyeColor.entries) {
            val pedestal = AltarLayout.pedestalRect(color)
            val fire = AltarLayout.fireRect(color)
            withinPanel(pedestal)
            withinPanel(fire)
            disjoint(label, pedestal)
            disjoint(label, fire)
            for (rect in decorations) {
                disjoint(fire, rect)
                disjoint(pedestal, rect)
            }
        }
    }

    private fun withinPanel(rect: AltarLayout.Rect) {
        assertTrue(
            rect.x >= 0 && rect.y >= 0 && rect.right <= AltarLayout.PANEL_WIDTH && rect.bottom <= AltarLayout.PANEL_HEIGHT,
            "$rect outside panel",
        )
    }

    private fun disjoint(a: AltarLayout.Rect, b: AltarLayout.Rect) {
        assertFalse(a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom, "$a overlaps $b")
    }
}
