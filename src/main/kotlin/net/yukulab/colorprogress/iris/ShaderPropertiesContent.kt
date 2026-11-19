package net.yukulab.colorprogress.iris

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.BoatItem
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorSource

fun blockPropertyEntries(): Map<Identifier, DyeColor> = propertyEntries(BuiltInRegistries.BLOCK.keySet())

fun itemPropertyEntries(): Map<Identifier, DyeColor> = propertyEntries(BuiltInRegistries.ITEM.keySet())

/**
 * Boat entities share their id with the boat item that places them, and take that item's color
 * (including overrides) because they render no item for the shader to read the color from. Unlike item
 * properties, a gray default is emitted too: omitting it would leave the entity to the HSV guess.
 */
fun boatEntityPropertyEntries(): Map<Identifier, DyeColor> = BuiltInRegistries.ITEM.keySet()
    .filter { it.namespace == "minecraft" }
    .filter { BuiltInRegistries.ITEM.getValue(it) is BoatItem && BuiltInRegistries.ENTITY_TYPE.containsKey(it) }
    .associateWith { ColorLookup.resolveSource(it).color }

fun renderBlockPropertiesFile(): String = renderBlockProperties(blockPropertyEntries())

fun renderItemPropertiesFile(): String = renderItemProperties(itemPropertyEntries())

fun renderEntityPropertiesFile(): String = renderEntityProperties(boatEntityPropertyEntries())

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
