package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Block
import net.yukulab.colorprogress.altar.SpawnAltarPlacer
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState

class AltarSpawnGameTest {
    @GameTest(maxTicks = 100)
    fun spawnAltarIsPlacedExactlyOnce(helper: GameTestHelper) {
        val level = helper.level
        val server = level.server
        val state = ColorProgressState.get(server)
        val target = checkNotNull(SpawnAltarPlacer.findSpawnAltarPos(level)) {
            "No suitable altar spot around the spawn point"
        }
        val previousFlag = state.isAltarPlaced
        val previousBlock = level.getBlockState(target)
        if (previousBlock.block == ModBlocks.ALTAR) {
            level.removeBlock(target, false)
        }
        state.clearAltarPlaced()

        val placed = SpawnAltarPlacer.placeSpawnAltarIfNeeded(server)
        check(placed) { "First placement invocation should place the altar" }
        check(level.getBlockState(target).block == ModBlocks.ALTAR) { "Altar missing at $target" }
        check(state.isAltarPlaced) { "altarPlaced flag did not flip" }

        level.removeBlock(target, false)
        val placedAgain = SpawnAltarPlacer.placeSpawnAltarIfNeeded(server)
        check(!placedAgain) { "Second invocation must not place another altar" }
        check(level.getBlockState(target).block != ModBlocks.ALTAR) { "Altar was re-placed on second invocation" }
        check(state.isAltarPlaced) { "altarPlaced flag must stay set after the second invocation" }

        level.setBlock(target, previousBlock, Block.UPDATE_ALL)
        if (previousFlag) state.markAltarPlaced() else state.clearAltarPlaced()
        helper.succeed()
    }
}
