package net.yukulab.colorprogress.iris

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorSource

fun blockPropertyEntries(): Map<Identifier, DyeColor> = propertyEntries(BuiltInRegistries.BLOCK.keySet())

fun itemPropertyEntries(): Map<Identifier, DyeColor> = propertyEntries(BuiltInRegistries.ITEM.keySet())

fun renderBlockPropertiesFile(): String = renderBlockProperties(blockPropertyEntries())

fun renderItemPropertiesFile(): String = renderItemProperties(itemPropertyEntries())

private fun propertyEntries(identifiers: Set<Identifier>): Map<Identifier, DyeColor> = buildMap {
    for (id in identifiers) {
        if (id.namespace != "minecraft") continue
        val source = ColorLookup.resolveSource(id)
        when (source.kind) {
            ColorSource.Kind.OVERRIDE, ColorSource.Kind.CURATED, ColorSource.Kind.CLASSIFIER -> put(id, source.color)
            ColorSource.Kind.DEFAULT -> Unit
        }
    }
}
