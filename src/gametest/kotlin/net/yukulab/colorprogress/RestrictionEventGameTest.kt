package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.event.player.AttackEntityCallback
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.alchemy.PotionContents
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.state.ColorProgressState
import java.util.Optional

class RestrictionEventGameTest {
    @GameTest
    fun potionUseFollowsContentsUnlockAndCategoryToggles(helper: GameTestHelper) {
        val player = helper.makeMockServerPlayerInLevel()
        val state = ColorProgressState.get(helper.level.server)
        val previousUnlocked = state.unlocked.toSet()
        val restrictions = AutoConfig.getConfigHolder(ModConfig::class.java).config.restrictions
        val previousConsume = restrictions.consumeUse
        val previousEquip = restrictions.equip
        val stack = ItemStack(Items.POTION, 2)
        stack.set(DataComponents.POTION_CONTENTS, PotionContents(Optional.empty(), Optional.of(0xB02E26), emptyList(), Optional.empty()))
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        fun use() = player.gameMode.useItem(player, helper.level, stack, InteractionHand.MAIN_HAND)
        try {
            restrictions.consumeUse = true
            restrictions.equip = true
            state.unlock(DyeColor.GRAY)
            state.removeUnlocked(DyeColor.RED)
            helper.assertValueEqual(use(), InteractionResult.FAIL, "red potion denied even when ID fallback gray is unlocked")
            helper.assertValueEqual(stack.count, 2, "denied potion count")
            helper.assertFalse(player.isUsingItem, "denied potion must not start drinking")
            state.removeUnlocked(DyeColor.GRAY)
            state.unlock(DyeColor.RED)
            helper.assertTrue(use().consumesAction(), "red unlock allows drinking despite gray being locked")
            helper.assertTrue(player.isUsingItem, "allowed potion starts drinking")
            player.stopUsingItem()
            state.removeUnlocked(DyeColor.RED)
            restrictions.consumeUse = false
            restrictions.equip = false
            helper.assertTrue(use().consumesAction(), "disabled item-use categories allow locked potion")
            helper.assertTrue(player.isUsingItem, "disabled restrictions allow drinking")
            helper.succeed()
        } finally {
            player.stopUsingItem()
            DyeColor.entries.forEach(state::removeUnlocked)
            previousUnlocked.forEach(state::unlock)
            restrictions.consumeUse = previousConsume
            restrictions.equip = previousEquip
        }
    }

    @GameTest
    fun lockedFoodUseIsRejected(helper: GameTestHelper) {
        val player = helper.makeMockServerPlayerInLevel()
        val stack = ItemStack(Items.BREAD, 2)
        ColorProgressState.get(helper.level.server).removeUnlocked(ColorLookup.colorOf(stack))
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
        ColorProgressState.get(helper.level.server).removeUnlocked(ColorLookup.colorOf(stack))
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)

        val result = AttackEntityCallback.EVENT.invoker().interact(player, helper.level, InteractionHand.MAIN_HAND, target, null)

        helper.assertValueEqual(result, InteractionResult.FAIL, "locked attack result")
        helper.succeed()
    }

    @GameTest
    fun evokerDamageRequiresGrayUnlock(helper: GameTestHelper) {
        assertBossDamageRequiresUnlock(helper, helper.spawnWithNoFreeWill(EntityTypes.EVOKER, BlockPos(1, 1, 1)), DyeColor.GRAY)
    }

    @GameTest
    fun piglinBruteDamageRequiresYellowUnlock(helper: GameTestHelper) {
        assertBossDamageRequiresUnlock(helper, helper.spawnWithNoFreeWill(EntityTypes.PIGLIN_BRUTE, BlockPos(1, 1, 1)), DyeColor.YELLOW)
    }

    @GameTest
    fun elderGuardianDamageRequiresCyanUnlock(helper: GameTestHelper) {
        assertBossDamageRequiresUnlock(helper, helper.spawnWithNoFreeWill(EntityTypes.ELDER_GUARDIAN, BlockPos(1, 1, 1)), DyeColor.CYAN)
    }

    @GameTest
    fun wardenDamageRequiresGreenUnlock(helper: GameTestHelper) {
        assertBossDamageRequiresUnlock(helper, helper.spawnWithNoFreeWill(EntityTypes.WARDEN, BlockPos(1, 1, 1)), DyeColor.GREEN)
    }

    @GameTest
    fun enderDragonDamageRequiresPurpleUnlock(helper: GameTestHelper) {
        assertBossDamageRequiresUnlock(helper, helper.spawnWithNoFreeWill(EntityTypes.ENDER_DRAGON, BlockPos(1, 1, 1)), DyeColor.PURPLE)
    }

    private fun assertBossDamageRequiresUnlock(helper: GameTestHelper, boss: Mob, color: DyeColor) {
        val level = helper.level
        val player = helper.makeMockServerPlayerInLevel()
        val damageSource = level.damageSources().playerAttack(player)
        val initialHealth = boss.health
        val state = ColorProgressState.get(level.server)
        val previousUnlocked = state.unlocked.toSet()
        fun hurt(): Boolean = if (boss is EnderDragon) {
            boss.hurt(level, boss.head, damageSource, 4.0f)
        } else {
            boss.hurtServer(level, damageSource, 4.0f)
        }
        try {
            state.removeUnlocked(color)
            boss.invulnerableTime = 0
            val lockedResult = hurt()
            helper.assertValueEqual(boss.health, initialHealth, "locked ${boss.type} health")
            helper.assertFalse(lockedResult, "locked ${boss.type} damage must be rejected")

            state.unlock(color)
            boss.invulnerableTime = 0
            val unlockedResult = hurt()
            helper.assertTrue(boss.health < initialHealth, "unlocked ${boss.type} must take damage")
            helper.assertTrue(unlockedResult, "unlocked ${boss.type} damage must be accepted")
            helper.succeed()
        } finally {
            DyeColor.entries.forEach(state::removeUnlocked)
            previousUnlocked.forEach(state::unlock)
        }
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
        state.removeUnlocked(DyeColor.BLACK)

        wither.hurtServer(level, damageSource, 4.0f)
        helper.assertValueEqual(wither.health, initialHealth, "locked wither health")

        state.unlock(DyeColor.BLACK)
        wither.invulnerableTime = 0
        wither.hurtServer(level, damageSource, 4.0f)

        helper.assertTrue(wither.health < initialHealth, "unlocked wither must take damage")
        helper.succeed()
    }
}
