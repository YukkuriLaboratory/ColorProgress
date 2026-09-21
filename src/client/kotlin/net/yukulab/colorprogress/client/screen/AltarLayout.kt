package net.yukulab.colorprogress.client.screen

/** Panel-relative, half-open geometry. Pedestals are ordered by DyeColor ordinal. */
object AltarLayout {
    const val PANEL_WIDTH = 320
    const val PANEL_HEIGHT = 236
    const val COLOR_NAME_CENTER_X = 160
    const val COLOR_NAME_Y = 44
    const val INVENTORY_LABEL_Y = 154
    const val INVENTORY_X = 8
    const val SLOT_PITCH = 18
    const val ITEM_SIZE = 16
    const val HOTBAR_Y = 218

    data class Point(val x: Int, val y: Int)

    data class Rect(val x: Int, val y: Int, val width: Int, val height: Int) {
        val right: Int get() = x + width
        val bottom: Int get() = y + height

        fun contains(x: Int, y: Int): Boolean = x >= this.x && x < right && y >= this.y && y < bottom
    }

    val TORII = Rect(124, 54, 72, 72)
    val INPUT_SLOT = Rect(152, 96, ITEM_SIZE, ITEM_SIZE)
    val INPUT_BACKING = Rect(151, 95, 18, 18)
    val SANPOU = Rect(148, 102, 24, 24)
    val COLOR_NAME_ZONE = Rect(120, 44, 80, 10)
    val OFFER_BUTTON = Rect(132, 126, 56, 20)
    val CHASE_BUTTON = Rect(232, 6, 84, 20)
    val OVERLAY = Rect(60, 60, 200, 120)
    val OVERLAY_CONTENT = Rect(68, 80, 184, 92)
    val INVENTORY_ROWS = listOf(160, 178, 196)
    val PEDESTALS = listOf(
        Point(244, 42), Point(220, 80), Point(36, 120), Point(148, 16),
        Point(28, 80), Point(80, 120), Point(260, 120), Point(180, 16),
        Point(116, 16), Point(28, 40), Point(60, 40), Point(268, 80),
        Point(216, 120), Point(212, 40), Point(92, 40), Point(76, 80),
    )

    fun pedestalRect(index: Int): Rect = PEDESTALS[index].let { Rect(it.x, it.y, 24, 24) }

    fun fireAnchor(index: Int): Point = PEDESTALS[index].let { Point(it.x + 4, it.y - 16) }

    fun fireRect(index: Int): Rect = fireAnchor(index).let { Rect(it.x, it.y, 16, 16) }

    fun pedestalIndexAt(x: Int, y: Int): Int? = PEDESTALS.indices.firstOrNull { pedestalRect(it).contains(x, y) }

    fun inventorySlot(column: Int, y: Int): Rect = Rect(INVENTORY_X + column * SLOT_PITCH, y, ITEM_SIZE, ITEM_SIZE)
}
