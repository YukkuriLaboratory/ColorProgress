package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.CraftingMenu
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.yukulab.colorprogress.state.ColorProgressState

class CraftingGuardGameTest {
    @GameTest(maxTicks = 100)
    fun lockedIngredientsHideResultUntilColorIsUnlocked(helper: GameTestHelper) {
        val state = ColorProgressState.get(helper.level.server)
        val brownWasUnlocked = DyeColor.BROWN in state.unlocked
        state.unlocked.remove(DyeColor.BROWN)

        try {
            val player = helper.mockServerPlayer()
            val menu = helper.craftingMenu(player)
            menu.getInputGridSlots()[0].set(ItemStack(Items.OAK_PLANKS))
            menu.getInputGridSlots()[3].set(ItemStack(Items.OAK_PLANKS))

            check(menu.resultSlot.item.isEmpty) { "Locked brown planks exposed a crafting result" }

            state.unlock(DyeColor.BROWN)
            menu.slotsChanged(menu.getInputGridSlots()[0].container)

            check(menu.resultSlot.item.`is`(Items.STICK)) { "Unlocked brown planks did not produce sticks" }
            helper.succeed()
        } finally {
            if (brownWasUnlocked) {
                state.unlock(DyeColor.BROWN)
            } else {
                state.unlocked.remove(DyeColor.BROWN)
            }
        }
    }

    @GameTest(maxTicks = 100)
    fun configuredAltarRecipeRemainsCraftableWhileIngredientsAreLocked(helper: GameTestHelper) {
        val state = ColorProgressState.get(helper.level.server)
        val grayWasUnlocked = DyeColor.GRAY in state.unlocked
        val purpleWasUnlocked = DyeColor.PURPLE in state.unlocked
        state.unlocked.remove(DyeColor.GRAY)
        state.unlocked.remove(DyeColor.PURPLE)

        try {
            val player = helper.mockServerPlayer()
            val menu = helper.craftingMenu(player)
            for (index in menu.getInputGridSlots().indices) {
                val item = if (index == 4) Items.AMETHYST_SHARD else Items.COBBLESTONE
                menu.getInputGridSlots()[index].set(ItemStack(item))
            }

            check(!menu.resultSlot.item.isEmpty) { "Exempt colorprogress:altar recipe was hidden" }
            helper.succeed()
        } finally {
            if (grayWasUnlocked) state.unlock(DyeColor.GRAY) else state.unlocked.remove(DyeColor.GRAY)
            if (purpleWasUnlocked) state.unlock(DyeColor.PURPLE) else state.unlocked.remove(DyeColor.PURPLE)
        }
    }

    @Suppress("DEPRECATION")
    private fun GameTestHelper.mockServerPlayer(): ServerPlayer = makeMockServerPlayerInLevel()

    private fun GameTestHelper.craftingMenu(player: ServerPlayer): CraftingMenu =
        CraftingMenu(1, player.inventory, ContainerLevelAccess.create(level, BlockPos(1, 1, 1)))
}
