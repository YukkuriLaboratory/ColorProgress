package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.attribute.EnvironmentAttributes
import net.minecraft.world.item.BucketItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.DispenserBlock
import net.minecraft.world.level.block.entity.DispenserBlockEntity
import net.minecraft.world.level.dimension.DimensionType
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3

class BossArenaGameTest {
    private fun arena(helper: GameTestHelper): ServerLevel = requireNotNull(
        helper.level.server.getLevel(
            ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("colorprogress", "boss_arena")),
        ),
    ) { "boss_arena dimension must exist" }

    @GameTest
    fun floorWallsAndVoid(helper: GameTestHelper) {
        val level = arena(helper)
        val bottom = level.minY
        for (x in -26..25) {
            for (z in -26..25) {
                val inside = x in -24..23 && z in -24..23
                val wall = x in -25..24 && z in -25..24 && (x == -25 || x == 24 || z == -25 || z == 24)
                val expected = when {
                    inside -> Blocks.BEDROCK
                    wall -> Blocks.BARRIER
                    else -> Blocks.AIR
                }
                helper.assertTrue(level.getBlockState(BlockPos(x, bottom, z)).`is`(expected), "floor at $x,$z")
                for (y in bottom + 1..level.maxY) {
                    val above = if (wall) Blocks.BARRIER else Blocks.AIR
                    helper.assertTrue(level.getBlockState(BlockPos(x, y, z)).`is`(above), "column at $x,$y,$z")
                }
            }
        }
        helper.succeed()
    }

    @GameTest
    fun playerPlacementDenied(helper: GameTestHelper) {
        val level = arena(helper)
        val player = helper.makeMockServerPlayerInLevel()
        val pos = BlockPos(0, level.minY, 0)
        val hit = BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)
        for (mode in listOf(GameType.SURVIVAL, GameType.CREATIVE)) {
            player.setGameMode(mode)
            val stack = ItemStack(Items.STONE, 2)
            player.setItemInHand(InteractionHand.MAIN_HAND, stack)
            val result = player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit)
            helper.assertValueEqual(result, InteractionResult.FAIL, "$mode placement result")
            helper.assertTrue(level.getBlockState(pos.above()).isAir, "$mode must not place stone")
            helper.assertValueEqual(stack.count, 2, "$mode must retain stack")
        }
        helper.succeed()
    }

    @GameTest
    fun dimensionEnvironment(helper: GameTestHelper) {
        val level = arena(helper)
        val type = level.dimensionType()
        helper.assertValueEqual(type.minY(), 0, "minimum Y")
        helper.assertValueEqual(type.height(), 384, "height")
        helper.assertValueEqual(type.ambientLight(), 1.0f, "full ambient light without effects")
        helper.assertValueEqual(type.skybox(), DimensionType.Skybox.NONE, "no celestial rendering")
        helper.assertFalse(type.hasSkyLight(), "no sky light")
        helper.assertFalse(type.hasCeiling(), "no ceiling")
        helper.assertTrue(type.hasFixedTime(), "fixed environment")
        val attributes = level.environmentAttributes()
        helper.assertFalse(attributes.getValue(EnvironmentAttributes.RESPAWN_ANCHOR_WORKS, BlockPos.ZERO), "anchor disabled")
        helper.assertFalse(attributes.getValue(EnvironmentAttributes.BED_RULE, BlockPos.ZERO).canSetSpawn(level), "bed spawn disabled")
        helper.assertFalse(attributes.getValue(EnvironmentAttributes.BED_RULE, BlockPos.ZERO).canSleep(level), "sleep disabled")
        helper.succeed()
    }

    @GameTest
    fun bucketAndDispenserPlacementDenied(helper: GameTestHelper) {
        val level = arena(helper)
        val target = BlockPos(100, level.minY + 1, 100)
        val bucket = Items.WATER_BUCKET as BucketItem
        helper.assertFalse(bucket.emptyContents(null, level, target, null), "direct bucket placement denied")
        helper.assertTrue(level.getBlockState(target).isAir, "bucket must not leave fluid")
        val dispenserPos = target.west()
        val state = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST)
        level.setBlockAndUpdate(dispenserPos, state)
        val dispenser = level.getBlockEntity(dispenserPos) as DispenserBlockEntity
        dispenser.setItem(0, ItemStack(Items.WATER_BUCKET))
        state.tick(level, dispenserPos, level.random)
        helper.assertTrue(level.getBlockState(target).isAir, "dispenser must not leave fluid")
        helper.assertTrue(dispenser.getItem(0).`is`(Items.WATER_BUCKET), "dispenser must retain bucket")
        level.removeBlock(dispenserPos, false)
        helper.succeed()
    }
}
