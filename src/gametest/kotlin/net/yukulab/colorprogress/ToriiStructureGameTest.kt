package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings
import net.yukulab.colorprogress.portal.ToriiPortalBlock
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModBlocks

class ToriiStructureGameTest {
    @GameTest
    fun placesRotatedTemplateFacingEast(helper: GameTestHelper) {
        val level = helper.level
        val facing = Direction.EAST
        val anchor = helper.absolutePos(BlockPos(3, 2, 1))
        // The east-facing gate opens toward x+: front floor = anchor.east(), gate hole spans anchor..anchor.south().
        val origin = anchor.offset(1, -1, -3)
        val positions = ToriiStructure.volumePositions(anchor, facing)
        val previous = positions.associateWith(level::getBlockState)
        val template = level.server.structureTemplateManager.get(Identifier.parse("colorprogress:torii")).orElseThrow()
        val palette = listOf(
            Blocks.AIR,
            Blocks.CONCRETE.pick(DyeColor.RED),
            Blocks.CONCRETE_STAIRS.pick(DyeColor.RED),
            Blocks.CONCRETE.pick(DyeColor.BLACK),
            Blocks.CONCRETE_SLAB.pick(DyeColor.BLACK),
            Blocks.CHISELED_STONE_BRICKS,
            Blocks.POLISHED_ANDESITE,
        )
        val expected = palette.flatMap { template.filterBlocks(origin, StructurePlaceSettings().setRotation(Rotation.CLOCKWISE_90), it) }
            .associate { it.pos() to it.state() }
        try {
            check(positions.size == 192 && expected.size == 192 && expected.keys == positions.toSet()) {
                "Rotated template must fill exactly the east-facing volume"
            }
            positions.forEach { level.setBlock(it, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS or Block.UPDATE_KNOWN_SHAPE) }
            check(!ToriiStructure.hasPortal(level, anchor, facing))
            val placement = checkNotNull(ToriiStructure.prepare(level, anchor, facing)) { "Rotated template should prepare" }
            check(placement.place()) { "Rotated whole template should place" }
            val portals = (0..1).flatMap { x -> (0..2).map { y -> anchor.relative(Direction.SOUTH, x).above(y) } }.toSet()
            check(ToriiStructure.portalPositions(anchor, facing).toSet() == portals && portals.size == 6)
            for ((pos, state) in expected) {
                val wanted =
                    if (pos in portals) ModBlocks.TORII_PORTAL.defaultBlockState().setValue(ToriiPortalBlock.FACING, facing) else state
                check(level.getBlockState(pos) == wanted) { "East-facing structure left wrong block at $pos" }
            }
            check(level.getBlockState(anchor.below()).`is`(Blocks.POLISHED_ANDESITE)) { "Gate hole floor must sit under the anchor" }
            check(
                level.getBlockState(ToriiStructure.frontOf(anchor, facing).below()).`is`(Blocks.CHISELED_STONE_BRICKS),
            ) { "East-facing arrival must have a front floor" }
            check(ToriiStructure.hasPortal(level, anchor, facing))
            check(!ToriiStructure.hasPortal(level, anchor, Direction.NORTH)) { "The rotated gate must not match a north-facing probe" }
        } finally {
            previous.forEach { (pos, state) -> level.setBlock(pos, state, Block.UPDATE_ALL or Block.UPDATE_KNOWN_SHAPE) }
        }
        helper.succeed()
    }

    @GameTest
    fun placesWholeTemplateWithGroundLevelFloorAirAndSixPortalBlocks(helper: GameTestHelper) {
        val level = helper.level
        val anchor = helper.absolutePos(BlockPos(3, 2, 1))
        val origin = anchor.offset(-3, -1, -1)
        val positions = ToriiStructure.volumePositions(anchor)
        val previous = positions.associateWith(level::getBlockState)
        val template = level.server.structureTemplateManager.get(Identifier.parse("colorprogress:torii")).orElseThrow()
        val palette = listOf(
            Blocks.AIR,
            Blocks.CONCRETE.pick(DyeColor.RED),
            Blocks.CONCRETE_STAIRS.pick(DyeColor.RED),
            Blocks.CONCRETE.pick(DyeColor.BLACK),
            Blocks.CONCRETE_SLAB.pick(DyeColor.BLACK),
            Blocks.CHISELED_STONE_BRICKS,
            Blocks.POLISHED_ANDESITE,
        )
        val expected = palette.flatMap { template.filterBlocks(origin, StructurePlaceSettings(), it) }.associate { it.pos() to it.state() }
        try {
            check(positions.size == 192 && positions.toSet().size == 192)
            check(positions.minOf { it.y } == anchor.y - 1 && positions.maxOf { it.y } == anchor.y + 6)
            check(expected.size == 192 && expected.values.any { it.isAir }) { "Fixture must cover the full template including AIR" }
            for (background in listOf(Blocks.STONE, Blocks.WATER)) {
                positions.forEach { level.setBlock(it, background.defaultBlockState(), Block.UPDATE_CLIENTS or Block.UPDATE_KNOWN_SHAPE) }
                check(!ToriiStructure.hasPortal(level, anchor))
                val placement = checkNotNull(ToriiStructure.prepare(level, anchor)) { "Valid template should prepare" }
                check(positions.all { level.getBlockState(it).`is`(background) }) { "Preparation must not mutate blocks" }
                check(placement.place()) { "Valid whole template should place over $background" }
                val portals = (0..1).flatMap { x -> (0..2).map { y -> anchor.offset(x, y, 0) } }.toSet()
                check(ToriiStructure.portalPositions(anchor).toSet() == portals)
                check(positions.count { level.getBlockState(it).`is`(ModBlocks.TORII_PORTAL) } == 6)
                for ((pos, state) in expected) {
                    val wanted =
                        if (pos in portals) {
                            ModBlocks.TORII_PORTAL.defaultBlockState().setValue(ToriiPortalBlock.FACING, Direction.NORTH)
                        } else {
                            state
                        }
                    check(level.getBlockState(pos) == wanted) {
                        "$background left wrong structure block at $pos: ${level.getBlockState(pos)}"
                    }
                    check(level.getFluidState(pos).isEmpty) { "Template must not inherit surrounding waterlogging at $pos" }
                }
                check(level.getBlockState(anchor.below()).`is`(Blocks.POLISHED_ANDESITE)) {
                    "Opening floor must occupy the ground below anchor"
                }
                check(level.getBlockState(anchor.north().below()).`is`(Blocks.CHISELED_STONE_BRICKS)) { "Arrival must have a front floor" }
                check(ToriiStructure.hasPortal(level, anchor))
                level.setBlock(anchor.above(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
                check(!ToriiStructure.hasPortal(level, anchor)) { "A partial opening must not identify a complete gate" }
            }
        } finally {
            previous.forEach { (pos, state) -> level.setBlock(pos, state, Block.UPDATE_ALL or Block.UPDATE_KNOWN_SHAPE) }
        }
        helper.succeed()
    }

    @GameTest
    fun rejectsWorldHeightBorderAndUnloadedChunksWithoutMutation(helper: GameTestHelper) {
        val level = helper.level
        val anchor = helper.absolutePos(BlockPos(3, 2, 1))
        val previous = ToriiStructure.volumePositions(anchor).associateWith(level::getBlockState)
        for (invalid in listOf(anchor.atY(level.minY), anchor.atY(level.maxY - 3))) {
            check(ToriiStructure.prepare(level, invalid) == null && !ToriiStructure.place(level, invalid)) {
                "Out-of-height placement must fail"
            }
        }
        val unloaded = anchor.offset(4096, 0, 4096)
        check(!level.hasChunkAt(unloaded)) { "Unloaded-chunk fixture unexpectedly loaded" }
        check(ToriiStructure.prepare(level, unloaded) == null && !ToriiStructure.place(level, unloaded))
        check(!level.hasChunkAt(unloaded)) { "Rejected placement must not load distant chunks" }
        val border = level.worldBorder
        val oldX = border.centerX
        val oldZ = border.centerZ
        val oldSize = border.size
        try {
            border.setCenter(anchor.x.toDouble(), anchor.z.toDouble())
            border.size = 8.0
            check(ToriiStructure.prepare(level, anchor) == null && !ToriiStructure.place(level, anchor)) {
                "Whole volume must fit inside border"
            }
            check(previous.all { (pos, state) -> level.getBlockState(pos) == state }) {
                "Rejected placement must leave the world unchanged"
            }
        } finally {
            border.setCenter(oldX, oldZ)
            border.size = oldSize
        }
        helper.succeed()
    }
}
