package net.yukulab.colorprogress.client.screen

import net.minecraft.world.item.DyeColor

/** Panel-relative, half-open geometry. Pedestals are keyed by DyeColor. */
object AltarLayout {
    const val PANEL_WIDTH = 216
    const val PANEL_HEIGHT = 236
    const val INVENTORY_LABEL_Y = 154
    const val INVENTORY_X = 27
    const val SLOT_PITCH = 18
    const val ITEM_SIZE = 16
    const val HOTBAR_Y = 218

    // Vanilla font.lineHeight - 1; shared by rendering and the pure layout contract.
    const val GLYPH_STEP = 8
    const val PLAQUE_PADDING = 3
    const val PLAQUE_COLUMN_GAP = 2

    data class Point(val x: Int, val y: Int)

    data class Rect(val x: Int, val y: Int, val width: Int, val height: Int) {
        val right: Int get() = x + width
        val bottom: Int get() = y + height

        fun contains(x: Int, y: Int): Boolean = x >= this.x && x < right && y >= this.y && y < bottom
    }

    val TORII = Rect(72, 49, 72, 72)
    val INPUT_SLOT = Rect(100, 96, ITEM_SIZE, ITEM_SIZE)
    val INPUT_BACKING = Rect(99, 95, 18, 18)
    val SANPOU = Rect(96, 102, 24, 24)
    val OFFER_BUTTON = Rect(80, 126, 56, 20)
    val CHASE_BUTTON = Rect(128, 2, 84, 20)
    val OVERLAY = Rect(8, 60, 200, 120)
    val OVERLAY_CONTENT = Rect(16, 80, 184, 92)
    val INVENTORY_ROWS = listOf(160, 178, 196)

    // Flame sprite offset from its pedestal's top-left corner; zero parks the sprite
    // over the pedestal's upper part, negative Y lifts it up and out of the pedestal.
    const val FIRE_OFFSET_X = 4
    const val FIRE_OFFSET_Y = 0

    // Pedestal positions keyed by color, grouped by visual row so each entry can be
    // tuned independently. Hitbox overlap regions resolve by map insertion order
    // (crest colors first). RED is drawn separately after the torii, in front of the gate.
    val PEDESTALS: Map<DyeColor, Point> =
        mapOf(
            // crest
            DyeColor.LIGHT_BLUE to Point(96, 14), // crest top center
            DyeColor.WHITE to Point(64, 24), // crest flank, left
            DyeColor.GRAY to Point(128, 24), // crest flank, right
            // mid arc
            DyeColor.CYAN to Point(21, 36), // mid arc, far left
            DyeColor.LIGHT_GRAY to Point(171, 36), // mid arc, far right
            DyeColor.PURPLE to Point(49, 46), // mid arc, left
            DyeColor.GREEN to Point(143, 46), // mid arc, right
            // inside the gate (altar screen renders it in front of the torii)
            DyeColor.RED to Point(96, 39),
            // torii sides
            DyeColor.YELLOW to Point(16, 71), // torii side, far left
            DyeColor.BLACK to Point(42, 81), // torii side, left inner
            DyeColor.ORANGE to Point(150, 81), // torii side, right inner
            DyeColor.BLUE to Point(176, 71), // torii side, far right
            // bottom row
            DyeColor.MAGENTA to Point(8, 106), // bottom row, far left
            DyeColor.LIME to Point(47, 116), // bottom row, left inner
            DyeColor.BROWN to Point(145, 116), // bottom row, right inner
            DyeColor.PINK to Point(184, 106), // bottom row, far right
        )

    // The mock carries the offered color's name on the gate-front plaque, which is the
    // TORII's untinted top plate: the zone rides that pedestal's own position.
    val COLOR_NAME_ZONE = TORII.let { Rect(it.x + 25, it.y + 18, 20, 8) }
    val COLOR_NAME_Y = COLOR_NAME_ZONE.y
    val MAX_GLYPH_ROWS = (INPUT_BACKING.y - 2 * PLAQUE_PADDING) / GLYPH_STEP

    fun verticalColumns(displayName: String): List<String> {
        if (displayName.isBlank()) return emptyList()
        return displayName.trim().split(Regex("\\s+")).flatMap { it.chunked(MAX_GLYPH_ROWS) }
    }

    fun plaqueRect(wordCount: Int, longestWordGlyphs: Int, maxGlyphWidth: Int): Rect {
        require(longestWordGlyphs in 1..MAX_GLYPH_ROWS) { "Plaque columns must fit the available glyph rows" }
        require(wordCount in 1..maxColumns(maxGlyphWidth)) { "Plaque columns must fit the available panel width" }
        val width = wordCount * (maxGlyphWidth + PLAQUE_COLUMN_GAP) + 2 * PLAQUE_PADDING
        val height = longestWordGlyphs * GLYPH_STEP + 2 * PLAQUE_PADDING
        // Move only as far up as needed to keep the padded plaque above the input backing.
        val top = minOf(COLOR_NAME_ZONE.y - PLAQUE_PADDING, INPUT_BACKING.y - height)
        val rect = Rect(TORII.x + TORII.width / 2 - width / 2, top, width, height)
        require(rect.x >= 0 && rect.right <= PANEL_WIDTH && rect.y >= 0 && rect.bottom <= minOf(PANEL_HEIGHT, INPUT_BACKING.y)) {
            "Plaque must fit within the panel above the input backing: $rect"
        }
        return rect
    }

    fun maxColumns(glyphWidth: Int): Int {
        require(glyphWidth >= 0)
        return ((PANEL_WIDTH - 2 * PLAQUE_PADDING) / (glyphWidth.toLong() + PLAQUE_COLUMN_GAP)).toInt()
    }

    // The finite panel intentionally truncates oversized translations, retaining their leading columns.
    fun capColumns(columns: List<String>, maxGlyphWidth: Int): List<String> = columns.take(maxColumns(maxGlyphWidth))

    fun pedestalRect(color: DyeColor): Rect = PEDESTALS.getValue(color).let { Rect(it.x, it.y, 24, 24) }

    fun fireAnchor(color: DyeColor): Point = PEDESTALS.getValue(color).let { Point(it.x + FIRE_OFFSET_X, it.y + FIRE_OFFSET_Y) }

    fun fireRect(color: DyeColor): Rect = fireAnchor(color).let { Rect(it.x, it.y, 16, 16) }

    fun pedestalIndexAt(x: Int, y: Int): Int? = PEDESTALS.entries.firstOrNull { pedestalRect(it.key).contains(x, y) }?.key?.ordinal

    fun inventorySlot(column: Int, y: Int): Rect = Rect(INVENTORY_X + column * SLOT_PITCH, y, ITEM_SIZE, ITEM_SIZE)
}
