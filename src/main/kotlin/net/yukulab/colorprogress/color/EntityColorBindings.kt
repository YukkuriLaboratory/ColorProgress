package net.yukulab.colorprogress.color

import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor

/**
 * Entities and placed heads that take the color of an item instead of being judged by pixel hue.
 *
 * The color is always the resolved color of the bound item ([ColorLookup.resolveSource]), so classification and
 * color assignments (overrides) apply to the placed entity exactly as they apply to the item.
 */
object EntityColorBindings {
    private fun minecraft(path: String): Identifier = Identifier.withDefaultNamespace(path)

    /** Pseudo entity id Iris reports for the beams between end crystals and the dragon (see Iris `MixinEnderDragonRenderer`). */
    val END_CRYSTAL_BEAM: Identifier = minecraft("end_crystal_beam")

    /** Every render of these entity types takes the bound item's color: emitted into `entity.properties`. */
    val wholeEntity: Map<Identifier, Identifier> = linkedMapOf(
        "wind_charge" to "wind_charge",
        "breeze_wind_charge" to "wind_charge",
        "trident" to "trident",
        "end_crystal" to "end_crystal",
        "end_crystal_beam" to "end_crystal",
        "cod" to "cod",
        "salmon" to "salmon",
        "spectral_arrow" to "spectral_arrow",
        "leash_knot" to "lead",
    ).entries.associate { (entity, item) -> minecraft(entity) to minecraft(item) }

    /**
     * Entity types drawn in one fixed dye whatever they look like (dyed shulkers, the sulfur cube): unlike the item-bound
     * entities above, the color does not follow an item and no color assignment applies. Emitted into `entity.properties`.
     * Blocks drawn inside such an entity keep their own judgement (see `SulfurCubeContainedBlockMixin`).
     */
    val fixedColorEntities: Map<Identifier, DyeColor> = linkedMapOf(
        "shulker" to DyeColor.PURPLE,
        "sulfur_cube" to DyeColor.YELLOW,
    ).entries.associate { (entity, dye) -> minecraft(entity) to dye }

    /**
     * Only the body model takes the bound item's color: the equipment, held items and framed contents render
     * with their own colors, so these entity ids are never put into `entity.properties`.
     */
    val bodyOnly: Map<Identifier, Identifier> = linkedMapOf(
        "armor_stand" to "armor_stand",
        "item_frame" to "item_frame",
        "glow_item_frame" to "glow_item_frame",
    ).entries.associate { (entity, item) -> minecraft(entity) to minecraft(item) }

    /** Item whose color the vanilla leash string takes. The string is drawn by a program without entity attributes. */
    val LEASH_ITEM: Identifier = minecraft("lead")

    /** Floor/standing head blocks, which share their id with the head item. */
    val floorHeads: Set<Identifier> = listOf(
        "skeleton_skull",
        "wither_skeleton_skull",
        "zombie_head",
        "player_head",
        "creeper_head",
        "dragon_head",
        "piglin_head",
    ).map(::minecraft).toSet()

    /** Wall-mounted head blocks mapped to the head item they drop, so they follow the same color as the floor head. */
    val wallHeads: Map<Identifier, Identifier> = linkedMapOf(
        "skeleton_wall_skull" to "skeleton_skull",
        "wither_skeleton_wall_skull" to "wither_skeleton_skull",
        "zombie_wall_head" to "zombie_head",
        "player_wall_head" to "player_head",
        "creeper_wall_head" to "creeper_head",
        "dragon_wall_head" to "dragon_head",
        "piglin_wall_head" to "piglin_head",
    ).entries.associate { (wall, floor) -> minecraft(wall) to minecraft(floor) }

    /** All fourteen head blocks. */
    val headBlocks: Set<Identifier> = floorHeads + wallHeads.keys

    /** The head item a wall head block resolves its color through; every other id is returned unchanged. */
    fun colorKey(id: Identifier): Identifier = wallHeads[id] ?: id

    fun colorOf(entityType: Identifier): DyeColor? {
        val item = wholeEntity[entityType] ?: bodyOnly[entityType] ?: return null
        return ColorLookup.resolveSource(item).color
    }
}
