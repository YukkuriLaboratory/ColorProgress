package net.yukulab.colorprogress.portal

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.MOD_ID
import net.yukulab.colorprogress.registry.ModBlocks

object ToriiStructure {
    // Spec (boss-spec-final.md): the return torii appears at the center of the arena floor
    // (blocks -17..17), the same midpoint reference as the boss and the summon ring.
    val RETURN_ANCHOR: BlockPos = BlockPos(0, 1, 0)
    private val TEMPLATE_ID = Identifier.fromNamespaceAndPath(MOD_ID, "torii")

    fun portalPositions(anchor: BlockPos, facing: Direction = Direction.NORTH): List<BlockPos> =
        (0..1).flatMap { x -> (0..2).map { y -> anchor.relative(facing.clockWise, x).above(y) } }

    fun volumePositions(anchor: BlockPos, facing: Direction = Direction.NORTH): List<BlockPos> {
        val width = facing.clockWise
        val depth = facing.opposite
        return (0..7).flatMap { x ->
            (0..7).flatMap { y ->
                (0..2).map { z -> anchor.relative(width, x - 3).relative(depth, z - 1).above(y - 1) }
            }
        }
    }

    /** Rotation that turns the template's north-facing gate to face `facing`. */
    fun rotationFor(facing: Direction): Rotation = when (facing) {
        Direction.EAST -> Rotation.CLOCKWISE_90
        Direction.SOUTH -> Rotation.CLOCKWISE_180
        Direction.WEST -> Rotation.COUNTERCLOCKWISE_90
        else -> Rotation.NONE
    }

    fun frontOf(anchor: BlockPos, facing: Direction): BlockPos = anchor.relative(facing)

    fun hasPortal(level: ServerLevel, anchor: BlockPos, facing: Direction = Direction.NORTH): Boolean =
        portalPositions(anchor, facing).all { level.getBlockState(it).`is`(ModBlocks.TORII_PORTAL) }

    /** The facing of the intact torii at [anchor], or null when no complete gate exists. */
    fun findFacing(level: ServerLevel, anchor: BlockPos): Direction? =
        Direction.Plane.HORIZONTAL.firstOrNull { hasPortal(level, anchor, it) }

    fun prepare(level: ServerLevel, anchor: BlockPos, facing: Direction = Direction.NORTH): Placement? {
        val positions = volumePositions(anchor, facing)
        if (level.isDebug || positions.any { !level.isInWorldBounds(it) || !level.worldBorder.isWithinBounds(it) }) return null
        if (positions.any { !level.hasChunkAt(it) }) return null
        val template = level.server.structureTemplateManager.get(TEMPLATE_ID).orElse(null) ?: return null
        if (template.size.x != 8 || template.size.y != 8 || template.size.z != 3) return null
        val origin = anchor.relative(facing.clockWise, -3)
            .relative(facing.opposite, -1)
            .below()
        val settings = StructurePlaceSettings().setIgnoreEntities(true).setKnownShape(true)
            .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
            .setRotation(rotationFor(facing))
        // Enumerate the selected palette, including AIR, without accessing the template's private palette storage.
        val blocks = BuiltInRegistries.BLOCK.flatMap { template.filterBlocks(origin, settings, it) }
        if (blocks.size != positions.size || blocks.map { it.pos() }.toSet() != positions.toSet()) return null
        val expected = blocks.associate { it.pos() to it.state() }.toMutableMap()
        val portals = portalPositions(anchor, facing)
        if (portals.any { expected[it]?.isAir != true }) return null
        portals.forEach { expected[it] = ModBlocks.TORII_PORTAL.defaultBlockState().setValue(ToriiPortalBlock.FACING, facing) }
        return Placement(level, anchor.immutable(), facing, origin, template, settings, expected)
    }

    fun place(level: ServerLevel, anchor: BlockPos, facing: Direction = Direction.NORTH): Boolean =
        prepare(level, anchor, facing)?.place() ?: false

    class Placement internal constructor(
        private val level: ServerLevel,
        private val anchor: BlockPos,
        private val facing: Direction,
        private val origin: BlockPos,
        private val template: StructureTemplate,
        private val settings: StructurePlaceSettings,
        private val expected: Map<BlockPos, BlockState>,
    ) {
        fun place(): Boolean {
            if (expected.keys.any { !level.isInWorldBounds(it) || !level.worldBorder.isWithinBounds(it) || !level.hasChunkAt(it) }) {
                return false
            }
            val flags = Block.UPDATE_ALL or Block.UPDATE_KNOWN_SHAPE
            if (!template.placeInWorld(level, origin, origin, settings, level.random, flags)) return false
            val portalState = ModBlocks.TORII_PORTAL.defaultBlockState().setValue(ToriiPortalBlock.FACING, facing)
            portalPositions(anchor, facing).forEach { level.setBlock(it, portalState, flags) }
            // StructureTemplate returns true even when individual block writes fail.
            if (!hasPortal(level, anchor, facing) || level.getBlockEntity(anchor) != null || expected.any { (pos, state) ->
                    level.getBlockState(pos) != state
                }
            ) {
                return false
            }
            movePlayersOutOfFrame()
            return true
        }

        private fun movePlayersOutOfFrame() {
            val front = Vec3.atBottomCenterOf(frontOf(anchor, facing))
            for (player in level.players()) {
                val intersectsFrame = expected.keys.any { pos ->
                    level.getBlockState(pos).getCollisionShape(level, pos).toAabbs().any { it.move(pos).intersects(player.boundingBox) }
                }
                if (!intersectsFrame) continue
                val destinationBox = player.boundingBox.move(front.subtract(player.position()))
                if (!level.noCollision(player, destinationBox)) continue
                player.teleportTo(level, front.x, front.y, front.z, emptySet(), player.yRot, player.xRot, false)
                player.deltaMovement = Vec3.ZERO
                player.resetFallDistance()
            }
        }
    }
}
