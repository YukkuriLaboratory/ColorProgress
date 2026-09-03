package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.FuelValues
import net.minecraft.world.level.block.entity.FurnaceBlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.restriction.RestrictionHooks
import net.yukulab.colorprogress.state.ColorProgressState

class WorldGuardGameTest {
    @GameTest
    fun lockedFurnaceBlocksMenuButNotAdjacentPlacement(helper: GameTestHelper) {
        val furnacePos = BlockPos(1, 1, 1)
        val placementPos = furnacePos.east()
        helper.setBlock(furnacePos, Blocks.FURNACE)
        val level = helper.level
        val furnaceState = helper.getBlockState(furnacePos)
        val progress = ColorProgressState.get(level.server)
        progress.unlocked.remove(ColorLookup.colorOf(furnaceState))
        val player: ServerPlayer = helper.makeMockServerPlayerInLevel()
        val hit =
            BlockHitResult(
                Vec3.atCenterOf(helper.absolutePos(furnacePos)),
                Direction.EAST,
                helper.absolutePos(furnacePos),
                false,
            )

        val initialMenu = player.containerMenu
        furnaceState.useWithoutItem(level, player, hit)
        helper.assertTrue(player.containerMenu === initialMenu, "locked furnace must not open a menu")

        val placementStack = ItemStack(Items.STONE)
        player.setItemInHand(InteractionHand.MAIN_HAND, placementStack)
        player.gameMode.useItemOn(player, level, placementStack, InteractionHand.MAIN_HAND, hit)
        helper.assertBlockPresent(Blocks.STONE, placementPos)

        progress.unlock(ColorLookup.colorOf(furnaceState))
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)
        furnaceState.useWithoutItem(level, player, hit)
        helper.assertTrue(player.containerMenu !== initialMenu, "unlocked furnace must open a menu")
        helper.succeed()
    }

    @GameTest
    fun lockedFuelHasNoBurnDuration(helper: GameTestHelper) {
        val level = helper.level
        val fuel = ItemStack(Items.COAL)
        val fuelColor = ColorLookup.colorOf(fuel)
        val progress = ColorProgressState.get(level.server)
        progress.unlocked.remove(fuelColor)
        val furnace = TestFurnaceBlockEntity(BlockPos.ZERO, Blocks.FURNACE.defaultBlockState())
        furnace.setLevel(level)

        helper.assertValueEqual(furnace.burnDuration(level.fuelValues(), fuel), 0, "locked fuel burn duration")

        progress.unlock(fuelColor)
        helper.assertTrue(furnace.burnDuration(level.fuelValues(), fuel) > 0, "unlocked fuel must burn")
        helper.succeed()
    }

    @GameTest
    fun lockedToolBehavesLikeBareHand(helper: GameTestHelper) {
        val level = helper.level
        RestrictionHooks.bindServer(level.server)
        val tool = ItemStack(Items.WOODEN_PICKAXE)
        val toolColor = ColorLookup.colorOf(tool)
        val progress = ColorProgressState.get(level.server)
        progress.unlocked.remove(toolColor)
        val stone = Blocks.STONE.defaultBlockState()

        helper.assertValueEqual(tool.getDestroySpeed(stone), 1.0f, "locked tool destroy speed")
        helper.assertFalse(tool.isCorrectToolForDrops(stone), "locked tool must not be correct for drops")

        progress.unlock(toolColor)
        helper.runAfterDelay(1) {
            progress.unlock(toolColor)
            helper.assertTrue(
                RestrictionHooks.isUsable(tool, "TOOL"),
                "tool facade must observe unlocked ${toolColor.getName()}; unlocked=${progress.unlocked}",
            )
            helper.assertTrue(
                tool.getDestroySpeed(stone) > 1.0f,
                "unlocked ${toolColor.getName()} tool must retain mining speed; unlocked=${progress.unlocked}",
            )
            helper.assertTrue(
                tool.isCorrectToolForDrops(stone),
                "unlocked ${toolColor.getName()} tool must be correct for drops; unlocked=${progress.unlocked}",
            )
            helper.succeed()
        }
    }

    @GameTest
    fun lockedPiglinCurrencyIsIgnored(helper: GameTestHelper) {
        val level = helper.level
        val piglin = helper.spawnWithNoFreeWill(EntityTypes.PIGLIN, BlockPos(1, 1, 1))
        val gold = ItemStack(Items.GOLD_INGOT)
        val goldColor = ColorLookup.colorOf(gold)
        val progress = ColorProgressState.get(level.server)
        progress.unlocked.remove(goldColor)

        helper.assertFalse(piglin.wantsToPickUp(level, gold), "piglin must ignore locked currency")

        val player = helper.makeMockServerPlayerInLevel()
        player.setItemInHand(InteractionHand.MAIN_HAND, gold)
        helper.assertValueEqual(
            piglin.mobInteract(player, InteractionHand.MAIN_HAND),
            InteractionResult.PASS,
            "piglin locked barter result",
        )
        helper.assertValueEqual(gold.count, 1, "piglin must not consume locked currency")
        helper.succeed()
    }

    private class TestFurnaceBlockEntity(position: BlockPos, state: BlockState) : FurnaceBlockEntity(position, state) {
        fun burnDuration(fuelValues: FuelValues, stack: ItemStack): Int = getBurnDuration(fuelValues, stack)
    }
}
