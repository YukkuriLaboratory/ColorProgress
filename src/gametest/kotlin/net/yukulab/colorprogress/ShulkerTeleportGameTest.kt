package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.monster.Shulker
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.boss.BossSummonSpawner
import kotlin.math.hypot

class ShulkerTeleportGameTest {
    @GameTest
    fun onlyBossSummonsStayWhenTheirSupportIsRemoved(helper: GameTestHelper) {
        val spawnPositions = listOf(BlockPos(1, 30, 1), BlockPos(25, 30, 1))
        val supports = spawnPositions.map { helper.absolutePos(it).below() }
        // Broad, isolated floors provide landing sites throughout the vanilla teleport radius.
        val originalBlocks = supports.flatMap { center ->
            (-8..8).flatMap { x -> (-8..8).map { z -> center.offset(x, 0, z) } }
        }.associateWith { helper.level.getBlockState(it) }
        val shulkers = mutableListOf<Shulker>()
        try {
            originalBlocks.keys.forEach { helper.level.setBlockAndUpdate(it, Blocks.STONE.defaultBlockState()) }
            spawnPositions.forEach { pos ->
                val shulker = helper.spawn(EntityTypes.SHULKER, pos)
                shulkers.add(shulker)
                shulker.setPersistenceRequired()
                shulker.random.setSeed(0L)
            }
            val (tagged, vanilla) = shulkers
            tagged.addTag(BossSummonSpawner.SUMMON_TAG)
            val initialPositions = shulkers.map { it.position() }
            shulkers.forEachIndexed { index, shulker ->
                check(shulker.attachFace == Direction.DOWN)
                check(shulker.blockPosition().below() == supports[index])
                check(helper.level.isEmptyBlock(shulker.blockPosition()))
                Direction.values().filter { it != Direction.DOWN }.forEach { direction ->
                    check(helper.level.isEmptyBlock(shulker.blockPosition().relative(direction))) {
                        "Fixture must have no alternative attachment at the starting position"
                    }
                }
            }
            supports.forEach { helper.level.setBlockAndUpdate(it, Blocks.AIR.defaultBlockState()) }
            var taggedMaxDisplacement = 0.0
            var vanillaMaxDisplacement = 0.0
            repeat(60) {
                shulkers.forEach { shulker ->
                    shulker.tickCount++
                    shulker.tick()
                    check(shulker.isAlive) { "Shulker must remain alive during teleport checks" }
                    check(shulker.x.isFinite() && shulker.y.isFinite() && shulker.z.isFinite()) {
                        "Shulker position must remain finite"
                    }
                }
                taggedMaxDisplacement = maxOf(
                    taggedMaxDisplacement,
                    hypot(tagged.x - initialPositions[0].x, tagged.z - initialPositions[0].z),
                )
                vanillaMaxDisplacement = maxOf(
                    vanillaMaxDisplacement,
                    hypot(vanilla.x - initialPositions[1].x, vanilla.z - initialPositions[1].z),
                )
            }
            check(vanillaMaxDisplacement >= 1.0) {
                "Vanilla control must teleport after support removal; displacement=$vanillaMaxDisplacement"
            }
            check(taggedMaxDisplacement < 1.0) {
                "Boss summon must stay put across all ticks; displacement=$taggedMaxDisplacement"
            }
        } finally {
            shulkers.forEach { it.discard() }
            originalBlocks.forEach { (pos, state) -> helper.level.setBlockAndUpdate(pos, state) }
        }
        helper.succeed()
    }
}
