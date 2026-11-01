package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.ComposterBlock
import net.minecraft.world.level.block.entity.HopperBlockEntity
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.state.ColorProgressState

class ComposterRestrictionGameTest {
    @GameTest
    fun compostingChecksHandHopperAndStoredInputsButAllowsLockedOutput(helper: GameTestHelper) {
        withProgress(helper) { progress ->
            val position = BlockPos(1, 1, 1)
            val absolute = helper.absolutePos(position)
            val block = Blocks.COMPOSTER as ComposterBlock
            helper.setBlock(position, block)
            val initial = helper.getBlockState(position)
            progress.unlock(ColorLookup.colorOf(initial))
            val seeds = ItemStack(Items.WHEAT_SEEDS)
            val inputColor = ColorLookup.colorOf(seeds)
            progress.removeUnlocked(inputColor)
            val player: Player = helper.makeMockServerPlayerInLevel()
            player.setItemInHand(InteractionHand.MAIN_HAND, seeds)
            val hit = BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false)

            initial.useItemOn(seeds, helper.level, player, InteractionHand.MAIN_HAND, hit)
            helper.assertValueEqual(seeds.count, 1, "locked hand input must remain held")
            helper.assertBlockProperty(position, ComposterBlock.LEVEL, 0)
            ComposterBlock.insertItem(player, initial, helper.level, seeds, absolute)
            helper.assertValueEqual(seeds.count, 1, "locked automatic input must remain intact")

            val input = block.getContainer(initial, helper.level, absolute)
            val remainder = HopperBlockEntity.addItem(null, input, seeds.copy(), Direction.UP)
            helper.assertValueEqual(remainder.count, 1, "hopper must keep locked compost input")
            helper.assertBlockProperty(position, ComposterBlock.LEVEL, 0)

            input.setItem(0, seeds.copy())
            input.setChanged()
            helper.assertValueEqual(input.getItem(0).count, 1, "stored locked input must not be consumed")
            helper.assertBlockProperty(position, ComposterBlock.LEVEL, 0)
            progress.unlock(inputColor)
            input.setChanged()
            helper.assertBlockProperty(position, ComposterBlock.LEVEL, 1)

            helper.setBlock(position, initial)
            val allowedInput = block.getContainer(initial, helper.level, absolute)
            val allowedRemainder = HopperBlockEntity.addItem(null, allowedInput, seeds.copy(), Direction.UP)
            helper.assertTrue(allowedRemainder.isEmpty, "hopper must accept unlocked compost input")
            helper.assertBlockProperty(position, ComposterBlock.LEVEL, 1)

            val ready = initial.setValue(ComposterBlock.LEVEL, 8)
            helper.setBlock(position, ready)
            progress.removeUnlocked(inputColor)
            progress.removeUnlocked(ColorLookup.colorOf(Items.BONE_MEAL))
            helper.assertFalse(
                ready.useItemOn(seeds, helper.level, player, InteractionHand.MAIN_HAND, hit) == InteractionResult.FAIL,
                "holding locked compost input must not block extraction from a ready composter",
            )
            val output = block.getContainer(ready, helper.level, absolute)
            helper.assertTrue(output.canTakeItemThroughFace(0, output.getItem(0), Direction.DOWN), "locked output may leave")
            helper.assertTrue(output.removeItem(0, 1).`is`(Items.BONE_MEAL), "locked bone meal must be obtainable")
        }
        helper.succeed()
    }

    @GameTest
    fun craftingToggleAllowsLockedCompostInput(helper: GameTestHelper) {
        withProgress(helper) { progress ->
            val position = BlockPos(1, 1, 1)
            helper.setBlock(position, Blocks.COMPOSTER)
            val state = helper.getBlockState(position)
            val input = ItemStack(Items.WHEAT_SEEDS)
            progress.removeUnlocked(ColorLookup.colorOf(input))
            AutoConfig.getConfigHolder(ModConfig::class.java).config.restrictions.crafting = false
            val container = (Blocks.COMPOSTER as ComposterBlock).getContainer(state, helper.level, helper.absolutePos(position))
            val remainder = HopperBlockEntity.addItem(null, container, input, Direction.UP)
            helper.assertTrue(remainder.isEmpty, "disabled crafting restriction must allow composting")
            helper.assertBlockProperty(position, ComposterBlock.LEVEL, 1)
        }
        helper.succeed()
    }

    private fun withProgress(helper: GameTestHelper, action: (ColorProgressState) -> Unit) {
        val progress = ColorProgressState.get(helper.level.server)
        val previous = progress.unlocked.toSet()
        val restrictions = AutoConfig.getConfigHolder(ModConfig::class.java).config.restrictions
        val crafting = restrictions.crafting
        try {
            restrictions.crafting = true
            action(progress)
        } finally {
            DyeColor.entries.forEach(progress::removeUnlocked)
            previous.forEach(progress::unlock)
            restrictions.crafting = crafting
        }
    }
}
