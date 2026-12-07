package net.yukulab.colorprogress.iris

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.BoatItem
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.color.ColorSource
import net.yukulab.colorprogress.color.CuratedStateColors
import net.yukulab.colorprogress.color.EntityColorBindings

/**
 * Placed heads follow their item's color, so every head block is emitted even when it resolves to the gray default:
 * omitting it would leave the head to the HSV guess. Wall heads resolve through the head item.
 */
fun blockPropertyEntries(): Map<Identifier, DyeColor> = propertyEntries(BuiltInRegistries.BLOCK.keySet() - END_SURFACE_BLOCK_IDS) +
    EntityColorBindings.headBlocks.associateWith { ColorLookup.resolveSource(it).color }

/**
 * End portals and gateways always get their own id (see [END_PORTAL_ID_BASE]) with the color they resolve to,
 * override or curated, the gray default included: the pack draws their starfield and needs the id to do so.
 */
fun endSurfacePropertyEntries(): Map<Identifier, DyeColor> = END_SURFACE_BLOCK_IDS
    .filter { BuiltInRegistries.BLOCK.containsKey(it) }
    .associateWith { ColorLookup.resolveSource(it).color }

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

/**
 * Boats plus every whole-entity binding (each takes the resolved color of its bound item, gray default included) and the
 * entity types fixed to one dye.
 */
fun entityPropertyEntries(): Map<Identifier, DyeColor> = boatEntityPropertyEntries() +
    EntityColorBindings.wholeEntity.mapValues { (_, item) -> ColorLookup.resolveSource(item).color } +
    EntityColorBindings.fixedColorEntities

/**
 * Blocks whose curated color depends on a state property, as Iris block-state entries keyed by their block.
 * An override of the block identifier colors every state alike, so such a block stays a plain entry.
 */
fun blockStatePropertyEntries(): Map<Identifier, Map<String, DyeColor>> = CuratedStateColors.variants
    .filterKeys { BuiltInRegistries.BLOCK.containsKey(it) && ColorOverrides.colorFor(it) == null }
    .mapValues { (id, variants) -> variants.associate { "$id:${it.property}=${it.value}" to it.color } }

fun renderBlockPropertiesFile(): String {
    val states = blockStatePropertyEntries()
    return renderBlockProperties(
        blockPropertyEntries() - states.keys,
        states.values.flatMap { it.entries }.associate { it.toPair() },
        endSurfacePropertyEntries(),
    )
}

fun renderItemPropertiesFile(): String = renderItemProperties(itemPropertyEntries())

fun renderEntityPropertiesFile(): String = renderEntityProperties(entityPropertyEntries())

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
