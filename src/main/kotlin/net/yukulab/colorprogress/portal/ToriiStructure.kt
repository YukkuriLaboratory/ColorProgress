package net.yukulab.colorprogress.portal

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.Block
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

    fun portalPositions(anchor: BlockPos): List<BlockPos> = (0..1).flatMap { x -> (0..2).map { y -> anchor.offset(x, y, 0) } }

    fun volumePositions(anchor: BlockPos): List<BlockPos> {
        val origin = anchor.offset(-3, -1, -1)
        return (0..7).flatMap { x -> (0..7).flatMap { y -> (0..2).map { z -> origin.offset(x, y, z) } } }
    }

    fun hasPortal(level: ServerLevel, anchor: BlockPos): Boolean = portalPositions(anchor).all {
        level.getBlockState(it).`is`(ModBlocks.TORII_PORTAL)
    }

    fun prepare(level: ServerLevel, anchor: BlockPos): Placement? {
        val positions = volumePositions(anchor)
        if (level.isDebug || positions.any { !level.isInWorldBounds(it) || !level.worldBorder.isWithinBounds(it) }) return null
        if (positions.any { !level.hasChunkAt(it) }) return null
        val template = level.server.structureTemplateManager.get(TEMPLATE_ID).orElse(null) ?: return null
        if (template.size.x != 8 || template.size.y != 8 || template.size.z != 3) return null
        val origin = anchor.offset(-3, -1, -1)
        val settings = StructurePlaceSettings().setIgnoreEntities(true).setKnownShape(true)
            .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
        // Enumerate the selected palette, including AIR, without accessing the template's private palette storage.
        val blocks = BuiltInRegistries.BLOCK.flatMap { template.filterBlocks(origin, settings, it) }
        if (blocks.size != positions.size || blocks.map { it.pos() }.toSet() != positions.toSet()) return null
        val expected = blocks.associate { it.pos() to it.state() }.toMutableMap()
        val portals = portalPositions(anchor)
        if (portals.any { expected[it]?.isAir != true }) return null
        portals.forEach { expected[it] = ModBlocks.TORII_PORTAL.defaultBlockState() }
        return Placement(level, anchor.immutable(), origin, template, settings, expected)
    }

    fun place(level: ServerLevel, anchor: BlockPos): Boolean = prepare(level, anchor)?.place() ?: false

    class Placement internal constructor(
        private val level: ServerLevel,
        private val anchor: BlockPos,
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
            portalPositions(anchor).forEach { level.setBlock(it, ModBlocks.TORII_PORTAL.defaultBlockState(), flags) }
            // StructureTemplate returns true even when individual block writes fail.
            if (!hasPortal(level, anchor) || level.getBlockEntity(anchor) != null || expected.any { (pos, state) ->
                    level.getBlockState(pos) != state
                }
            ) {
                return false
            }
            movePlayersOutOfFrame()
            return true
        }

        private fun movePlayersOutOfFrame() {
            val front = Vec3.atBottomCenterOf(anchor.north())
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
