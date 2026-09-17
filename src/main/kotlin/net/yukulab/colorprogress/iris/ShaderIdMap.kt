package net.yukulab.colorprogress.iris

import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor

const val ALTAR_ID = 10001
const val COLOR_ID_BASE = 20000
const val COLOR_COUNT = 16

fun colorId(color: DyeColor): Int = COLOR_ID_BASE + color.ordinal

fun dyeColorOf(id: Int): DyeColor? = if (id in COLOR_ID_BASE until COLOR_ID_BASE + COLOR_COUNT) {
    DyeColor.entries[id - COLOR_ID_BASE]
} else {
    null
}

fun renderBlockProperties(entries: Map<Identifier, DyeColor>): String =
    renderProperties(entries, "block.", "block.$ALTAR_ID=colorprogress:altar\nlayer.cutout=colorprogress:altar\n")

fun renderItemProperties(entries: Map<Identifier, DyeColor>): String = renderProperties(entries, "item.", "")

private fun renderProperties(entries: Map<Identifier, DyeColor>, prefix: String, header: String): String = buildString {
    append(header)
    DyeColor.entries.forEach { color ->
        val identifiers = entries
            .filterValues { it == color }
            .keys
            .sortedBy(Identifier::toString)
        if (identifiers.isNotEmpty()) {
            append(prefix)
            append(colorId(color))
            append('=')
            append(identifiers.joinToString(" "))
            append('\n')
        }
    }
}
