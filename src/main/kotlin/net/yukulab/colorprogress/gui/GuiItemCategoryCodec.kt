package net.yukulab.colorprogress.gui

import net.minecraft.world.item.DyeColor

object GuiItemCategoryCodec {
    const val NONE = 0

    fun encode(color: DyeColor): Int = color.ordinal + 1

    fun decode(code: Int): DyeColor? = DyeColor.entries.getOrNull(code - 1)

    fun vertexColor(color: DyeColor): Int = (0xFF shl 24) or (encode(color) shl 16)
}
