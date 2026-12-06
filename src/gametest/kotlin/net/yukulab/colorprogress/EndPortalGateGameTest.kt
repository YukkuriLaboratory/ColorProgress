package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.EndPortalFrameBlock
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.state.ColorProgressState

class EndPortalGateGameTest {
    @GameTest
    fun eyeInsertionRequiresLimeAndHonorsToggle(helper: GameTestHelper) {
        val level = helper.level
        val state = ColorProgressState.get(level.server)
        val previousUnlocked = state.unlocked.toSet()
        val restrictions = AutoConfig.getConfigHolder(ModConfig::class.java).config.restrictions
        val previousEndPortal = restrictions.endPortal
        val previousBlockInteraction = restrictions.blockInteraction
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(GameType.SURVIVAL)
        try {
            restrictions.endPortal = true
            // The eye is a lime item: with block interaction restricted it would be refused by that gate regardless of the
            // end portal toggle, so only the end portal gate is under test here.
            restrictions.blockInteraction = false
            state.removeUnlocked(DyeColor.LIME)

            val lockedPos = BlockPos(1, 1, 1)
            helper.setBlock(lockedPos, Blocks.END_PORTAL_FRAME)
            val lockedEye = ItemStack(Items.ENDER_EYE, 1)
            player.setItemInHand(InteractionHand.MAIN_HAND, lockedEye)
            helper.assertValueEqual(
                useEye(player, helper, lockedPos, lockedEye),
                InteractionResult.FAIL,
                "locked lime end portal activation",
            )
            helper.assertFalse(frameState(helper, lockedPos).getValue(EndPortalFrameBlock.HAS_EYE), "locked lime must keep the frame empty")
            helper.assertValueEqual(lockedEye.count, 1, "locked lime eye count")

            val unlockedPos = BlockPos(2, 1, 1)
            helper.setBlock(unlockedPos, Blocks.END_PORTAL_FRAME)
            state.unlock(DyeColor.LIME)
            val unlockedEye = ItemStack(Items.ENDER_EYE, 1)
            player.setItemInHand(InteractionHand.MAIN_HAND, unlockedEye)
            useEye(player, helper, unlockedPos, unlockedEye)
            helper.assertTrue(frameState(helper, unlockedPos).getValue(EndPortalFrameBlock.HAS_EYE), "unlocked lime must accept the eye")
            helper.assertValueEqual(unlockedEye.count, 0, "accepted eye count")

            val disabledPos = BlockPos(3, 1, 1)
            helper.setBlock(disabledPos, Blocks.END_PORTAL_FRAME)
            state.removeUnlocked(DyeColor.LIME)
            restrictions.endPortal = false
            val disabledEye = ItemStack(Items.ENDER_EYE, 1)
            player.setItemInHand(InteractionHand.MAIN_HAND, disabledEye)
            useEye(player, helper, disabledPos, disabledEye)
            helper.assertTrue(frameState(helper, disabledPos).getValue(EndPortalFrameBlock.HAS_EYE), "disabled toggle must accept the eye")
            helper.assertValueEqual(disabledEye.count, 0, "disabled toggle eye count")
            helper.succeed()
        } finally {
            restrictions.endPortal = previousEndPortal
            restrictions.blockInteraction = previousBlockInteraction
            DyeColor.entries.forEach(state::removeUnlocked)
            previousUnlocked.forEach(state::unlock)
        }
    }

    private fun useEye(
        player: net.minecraft.server.level.ServerPlayer,
        helper: GameTestHelper,
        pos: BlockPos,
        stack: ItemStack,
    ): InteractionResult {
        val absolute = helper.absolutePos(pos)
        val hit = BlockHitResult(Vec3.atCenterOf(absolute), Direction.NORTH, absolute, false)
        return player.gameMode.useItemOn(player, helper.level, stack, InteractionHand.MAIN_HAND, hit)
    }

    private fun frameState(helper: GameTestHelper, pos: BlockPos) = helper.getBlockState(pos)
}
