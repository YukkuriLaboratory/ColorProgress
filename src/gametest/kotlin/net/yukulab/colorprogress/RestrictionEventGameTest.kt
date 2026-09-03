package net.yukulab.colorprogress

import net.fabricmc.fabric.api.event.player.AttackEntityCallback
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.state.ColorProgressState

class RestrictionEventGameTest {
    @GameTest
    fun lockedFoodUseIsRejected(helper: GameTestHelper) {
        val player = helper.makeMockServerPlayerInLevel()
        val stack = ItemStack(Items.BREAD, 2)
        ColorProgressState.get(helper.level.server).unlocked.remove(ColorLookup.colorOf(stack))
        player.foodData.foodLevel = 10
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)

        val foodBefore = player.foodData.foodLevel
        val countBefore = stack.count
        val result = player.gameMode.useItem(player, helper.level, stack, InteractionHand.MAIN_HAND)

        helper.assertValueEqual(result, InteractionResult.FAIL, "locked food use result")
        helper.assertValueEqual(player.foodData.foodLevel, foodBefore, "locked food nutrition")
        helper.assertValueEqual(stack.count, countBefore, "locked food count")
        helper.succeed()
    }

    @GameTest
    fun lockedMainHandAttackIsRejected(helper: GameTestHelper) {
        val player = helper.makeMockServerPlayerInLevel()
        val target = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, BlockPos(1, 1, 1))
        val stack = ItemStack(Items.STONE_SWORD)
        ColorProgressState.get(helper.level.server).unlocked.remove(ColorLookup.colorOf(stack))
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)

        val result = AttackEntityCallback.EVENT.invoker().interact(player, helper.level, InteractionHand.MAIN_HAND, target, null)

        helper.assertValueEqual(result, InteractionResult.FAIL, "locked attack result")
        helper.succeed()
    }

    @GameTest
    fun witherDamageRequiresBlackUnlock(helper: GameTestHelper) {
        val level = helper.level
        val player = helper.makeMockServerPlayerInLevel()
        val wither = helper.spawnWithNoFreeWill(EntityTypes.WITHER, BlockPos(1, 1, 1))
        wither.invulnerableTime = 0
        val damageSource = level.damageSources().playerAttack(player)
        val initialHealth = wither.health
        val state = ColorProgressState.get(level.server)
        state.unlocked.remove(DyeColor.BLACK)

        wither.hurtServer(level, damageSource, 4.0f)
        helper.assertValueEqual(wither.health, initialHealth, "locked wither health")

        state.unlock(DyeColor.BLACK)
        wither.invulnerableTime = 0
        wither.hurtServer(level, damageSource, 4.0f)

        helper.assertTrue(wither.health < initialHealth, "unlocked wither must take damage")
        helper.succeed()
    }
}
