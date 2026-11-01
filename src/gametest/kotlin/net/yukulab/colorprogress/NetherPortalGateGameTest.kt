package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.state.ColorProgressState

class NetherPortalGateGameTest {
    @GameTest
    fun ignitionRequiresBlackAndHonorsToggle(helper: GameTestHelper) {
        val level = helper.level
        val state = ColorProgressState.get(level.server)
        val previousUnlocked = state.unlocked.toSet()
        val restrictions = AutoConfig.getConfigHolder(ModConfig::class.java).config.restrictions
        val previousNetherPortal = restrictions.netherPortal
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(GameType.SURVIVAL)
        try {
            restrictions.netherPortal = true
            val lockedInside = buildFrame(helper, z = 1)
            state.removeUnlocked(DyeColor.BLACK)
            ignite(helper, player, lockedInside.below())
            helper.assertBlockPresent(Blocks.FIRE, lockedInside)
            helper.assertFalse(helper.getBlockState(lockedInside).`is`(Blocks.NETHER_PORTAL), "locked black must not open the portal")

            val unlockedInside = buildFrame(helper, z = 4)
            state.unlock(DyeColor.BLACK)
            ignite(helper, player, unlockedInside.below())
            helper.assertBlockPresent(Blocks.NETHER_PORTAL, unlockedInside)

            val disabledInside = buildFrame(helper, z = 7)
            state.removeUnlocked(DyeColor.BLACK)
            restrictions.netherPortal = false
            ignite(helper, player, disabledInside.below())
            helper.assertBlockPresent(Blocks.NETHER_PORTAL, disabledInside)
            helper.succeed()
        } finally {
            restrictions.netherPortal = previousNetherPortal
            DyeColor.entries.forEach(state::removeUnlocked)
            previousUnlocked.forEach(state::unlock)
        }
    }

    /** Obsidian frame with a 2x3 interior; returns the interior block that ignition lands in. */
    private fun buildFrame(helper: GameTestHelper, z: Int): BlockPos {
        for (x in 1..4) {
            helper.setBlock(BlockPos(x, 1, z), Blocks.OBSIDIAN)
            helper.setBlock(BlockPos(x, 5, z), Blocks.OBSIDIAN)
        }
        for (y in 2..4) {
            helper.setBlock(BlockPos(1, y, z), Blocks.OBSIDIAN)
            helper.setBlock(BlockPos(4, y, z), Blocks.OBSIDIAN)
        }
        return BlockPos(2, 2, z)
    }

    private fun ignite(helper: GameTestHelper, player: ServerPlayer, pos: BlockPos) {
        val absolute = helper.absolutePos(pos)
        val hit = BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false)
        val stack = ItemStack(Items.FLINT_AND_STEEL, 1)
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        player.gameMode.useItemOn(player, helper.level, stack, InteractionHand.MAIN_HAND, hit)
    }
}
