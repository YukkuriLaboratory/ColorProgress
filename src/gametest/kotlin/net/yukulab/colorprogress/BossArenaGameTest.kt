package net.yukulab.colorprogress

import com.mojang.serialization.JsonOps
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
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
import net.yukulab.colorprogress.bossdim.BossArenaGeometry
import net.yukulab.colorprogress.bossdim.BossArenaMigration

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
        var floorBlocks = 0
        for (x in -26..25) {
            for (z in -26..25) {
                val inside = x in -17..17 && z in -17..17
                val wall = x in -18..18 && z in -18..18 && (x == -18 || x == 18 || z == -18 || z == 18)
                val expected = when {
                    inside -> Blocks.BEDROCK
                    wall -> Blocks.BARRIER
                    else -> Blocks.AIR
                }
                helper.assertTrue(level.getBlockState(BlockPos(x, bottom, z)).`is`(expected), "floor at $x,$z")
                if (inside) floorBlocks++
                for (y in bottom + 1..level.maxY) {
                    val above = if (wall) Blocks.BARRIER else Blocks.AIR
                    helper.assertTrue(level.getBlockState(BlockPos(x, y, z)).`is`(above), "column at $x,$y,$z")
                }
            }
        }
        helper.assertValueEqual(floorBlocks, 35 * 35, "playable floor area")
        helper.succeed()
    }

    @GameTest
    fun legacyArenaMigratesOnceAndPreservesCustomBlocks(helper: GameTestHelper) {
        val level = arena(helper)
        val positions = buildList {
            for (x in -25..24) {
                for (z in -25..24) {
                    val oldWall = x == -25 || x == 24 || z == -25 || z == 24
                    val top = if (oldWall || BossArenaGeometry.isWall(x, z)) level.maxY else level.minY
                    for (y in level.minY..top) add(BlockPos(x, y, z))
                }
            }
        }
        val custom = mapOf(
            BlockPos(-23, 0, 0) to Blocks.DIAMOND_BLOCK.defaultBlockState(),
            BlockPos(24, 7, 1) to Blocks.GOLD_BLOCK.defaultBlockState(),
            BlockPos(-18, 7, 0) to Blocks.EMERALD_BLOCK.defaultBlockState(),
            BlockPos(-26, 0, 0) to Blocks.BEDROCK.defaultBlockState(),
            BlockPos(-23, 5, 0) to Blocks.BEDROCK.defaultBlockState(),
        )
        val previous = (positions + custom.keys).associateWith(level::getBlockState)
        try {
            for (pos in positions) {
                val legacy = when {
                    pos.x == -25 || pos.x == 24 || pos.z == -25 || pos.z == 24 -> Blocks.BARRIER
                    pos.y == level.minY && pos.x in -24..23 && pos.z in -24..23 -> Blocks.BEDROCK
                    else -> Blocks.AIR
                }
                level.setBlock(pos, legacy.defaultBlockState(), 2)
            }
            custom.forEach { (pos, state) -> level.setBlock(pos, state, 2) }
            val migration = BossArenaMigration()
            check(migration.migrate(level) > 0) { "A legacy 48 x 48 arena must be migrated" }
            for (pos in positions) {
                val expected = custom[pos] ?: when {
                    BossArenaGeometry.isWall(pos.x, pos.z) -> Blocks.BARRIER
                    pos.y == level.minY && BossArenaGeometry.isFloor(pos.x, pos.z) -> Blocks.BEDROCK
                    else -> Blocks.AIR
                }.defaultBlockState()
                check(level.getBlockState(pos) == expected) { "Unexpected migrated arena block at $pos" }
            }
            custom.forEach { (pos, state) -> check(level.getBlockState(pos) == state) { "Custom block removed at $pos" } }
            check(BossArenaMigration().migrate(level) == 0) { "Repeating migration after an interrupted save must be idempotent" }

            val saved = BossArenaMigration.CODEC.encodeStart(JsonOps.INSTANCE, migration).getOrThrow()
            val reloaded = BossArenaMigration.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow()
            val laterBedrock = BlockPos(-24, 0, 0)
            val laterOpening = BlockPos(-18, 8, 0)
            level.setBlock(laterBedrock, Blocks.BEDROCK.defaultBlockState(), 2)
            level.setBlock(laterOpening, Blocks.AIR.defaultBlockState(), 2)
            check(reloaded.migrate(level) == 0) { "Saved completion must prevent later migrations" }
            check(level.getBlockState(laterBedrock).`is`(Blocks.BEDROCK) && level.getBlockState(laterOpening).isAir) {
                "Completed migration must not rewrite later world edits"
            }
        } finally {
            previous.forEach { (pos, state) -> level.setBlock(pos, state, 2) }
        }
        helper.succeed()
    }

    @GameTest
    fun returningPlayersRelocatedOnlyWhenOutsideArena(helper: GameTestHelper) {
        val level = arena(helper)
        val player = helper.makeMockServerPlayerInLevel()
        val velocity = Vec3(0.2, -0.4, 0.1)
        fun join() {
            ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(
                player.connection,
                ServerPlayNetworking.getSender(player),
                level.server,
            )
        }
        try {
            val overworldPosition = Vec3(23.5, 0.5, 23.5)
            player.setPos(overworldPosition)
            player.deltaMovement = velocity
            join()
            check(player.position() == overworldPosition && player.deltaMovement == velocity) { "Other dimensions must be untouched" }

            player.teleportTo(level, 0.5, 2.0, 0.5, emptySet(), 35f, 20f, false)
            val strandedPositions = listOf(
                Vec3(23.5, 2.0, 0.5), Vec3(-23.5, 2.0, 0.5),
                Vec3(0.5, 2.0, 23.5), Vec3(0.5, 2.0, -23.5),
                Vec3(17.9, 2.0, 0.5), Vec3(-16.9, 2.0, 0.5),
                Vec3(0.5, 2.0, 17.9), Vec3(0.5, 2.0, -16.9),
                Vec3(0.5, 0.5, 0.5), Vec3(0.5, -2.0, 0.5),
                Vec3(23.5, 125.0, 0.5),
            )
            for (position in strandedPositions) {
                player.setPos(position)
                player.deltaMovement = velocity
                player.fallDistance = 12.0
                join()
                val box = player.boundingBox
                check(box.minX >= -17 && box.maxX <= 18 && box.minZ >= -17 && box.maxZ <= 18 && box.minY >= 1) {
                    "Returning player still intersects or lies outside the resized arena: $position -> $box"
                }
                check(player.deltaMovement == Vec3.ZERO && player.fallDistance == 0.0) { "Relocation must clear movement and fall damage" }
                check(player.yRot == 35f && player.xRot == 20f) { "Relocation must preserve camera direction" }
                if (position.y >= 1.0) check(player.y == position.y) { "Safe height must be preserved" }
            }
            for (position in listOf(Vec3(0.5, 1.0, 0.5), Vec3(-16.69, 2.0, 17.69), Vec3(0.5, 125.0, 0.5))) {
                player.setPos(position)
                player.deltaMovement = velocity
                player.fallDistance = 12.0
                join()
                check(player.position() == position && player.deltaMovement == velocity && player.fallDistance == 12.0) {
                    "Already valid positions, including high creative flight, must remain untouched"
                }
            }
        } finally {
            level.server.playerList.remove(player)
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
