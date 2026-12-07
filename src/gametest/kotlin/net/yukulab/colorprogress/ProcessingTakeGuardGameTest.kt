package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.BrewingStandMenu
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.ContainerListener
import net.minecraft.world.inventory.EnchantmentMenu
import net.minecraft.world.inventory.FurnaceMenu
import net.minecraft.world.inventory.StonecutterMenu
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.item.alchemy.Potions
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.state.ColorProgressState
import net.yukulab.colorprogress.support.BossContentGuard

class ProcessingTakeGuardGameTest {
    @GameTest
    fun relockedInputInvalidatesEveryResultTakePath(helper: GameTestHelper) = withRestrictions(helper) { state, _ ->
        val inputColor = ColorLookup.colorOf(Items.STONE)
        val clickPaths = listOf(
            ContainerInput.PICKUP to 0,
            ContainerInput.PICKUP to 1,
            ContainerInput.QUICK_MOVE to 0,
            ContainerInput.SWAP to 0,
            ContainerInput.THROW to 0,
            ContainerInput.THROW to 1,
            ContainerInput.PICKUP_ALL to 0,
            ContainerInput.CLONE to 0,
        )
        for ((click, button) in clickPaths) {
            state.unlock(inputColor)
            val player = helper.makeMockPlayer(GameType.SURVIVAL)
            val menu = stonecutterWithResult(helper, player)
            val result = menu.getSlot(1).item.copy()
            if (click == ContainerInput.PICKUP_ALL) {
                menu.carried = result.copyWithCount(1)
            }
            player.abilities.instabuild = click == ContainerInput.CLONE
            state.removeUnlocked(inputColor)

            menu.clicked(if (click == ContainerInput.PICKUP_ALL) 2 else 1, button, click, player)

            helper.assertTrue(menu.getSlot(1).item.isEmpty, "$click must invalidate the stale result")
            helper.assertValueEqual(menu.getSlot(0).item.count, 2, "$click must not consume the locked input")
            helper.assertValueEqual(player.inventory.countItem(result.item), 0, "$click must not grant the result")
            helper.assertValueEqual(
                menu.carried.count,
                if (click == ContainerInput.PICKUP_ALL) 1 else 0,
                "$click must not add results to the cursor",
            )

            state.unlock(inputColor)
            menu.clickMenuButton(player, 0)
            helper.assertFalse(menu.getSlot(1).item.isEmpty, "$click must allow selecting the same recipe after unlocking")
            state.removeUnlocked(inputColor)
            menu.carried = ItemStack.EMPTY
            menu.clicked(0, 0, ContainerInput.PICKUP, player)
            helper.assertTrue(menu.carried.`is`(Items.STONE), "$click must still allow retrieving locked input")
            helper.assertValueEqual(menu.carried.count, 2, "$click must return the complete input stack")
        }
    }

    @GameTest
    fun lockedResultsAreClearedBeforeSlotSynchronization(helper: GameTestHelper) = withRestrictions(helper) { state, _ ->
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        val menu = StonecutterMenu(1, player.inventory)
        val publishedResults = mutableListOf<ItemStack>()
        menu.addSlotListener(object : ContainerListener {
            override fun slotChanged(container: AbstractContainerMenu, slotIndex: Int, itemStack: ItemStack) {
                if (slotIndex == 1) publishedResults.add(itemStack.copy())
            }

            override fun dataChanged(container: AbstractContainerMenu, id: Int, value: Int) {}
        })
        val inputColor = ColorLookup.colorOf(Items.STONE)
        state.removeUnlocked(inputColor)
        menu.getSlot(0).set(ItemStack(Items.STONE, 2))
        menu.clickMenuButton(player, 0)
        helper.assertTrue(publishedResults.all { it.isEmpty }, "locked input must never publish a usable result")

        state.unlock(inputColor)
        menu.clickMenuButton(player, 0)
        helper.assertTrue(publishedResults.any { !it.isEmpty }, "unlocked input must publish its recipe result")
        state.removeUnlocked(inputColor)
        menu.broadcastChanges()
        helper.assertTrue(publishedResults.last().isEmpty, "relocking must synchronize the cleared result")

        state.unlock(inputColor)
        menu.clickMenuButton(player, 0)
        helper.assertFalse(menu.getSlot(1).item.isEmpty, "synchronization guard must allow reselecting after unlock")
    }

    @GameTest
    fun lockedOutputColorStillAllowsNormalAndShiftResultPickup(helper: GameTestHelper) = withRestrictions(helper) { state, _ ->
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        val menu = stonecutterWithResult(helper, player)
        val result = menu.getSlot(1).item.copy()
        helper.assertFalse(result.`is`(Items.STONE), "stonecutting must produce a different item")
        val outputColor = DyeColor.entries.first { it != ColorLookup.colorOf(Items.STONE) }
        val previousAssignments = ColorOverrides.entries()
        try {
            ColorOverrides.applySynced(previousAssignments + (BuiltInRegistries.ITEM.getKey(result.item) to outputColor))
            state.removeUnlocked(outputColor)
            helper.assertValueEqual(ColorLookup.colorOf(result), outputColor, "result color override")

            menu.clicked(1, 0, ContainerInput.PICKUP, player)

            helper.assertTrue(ItemStack.isSameItemSameComponents(menu.carried, result), "locked output must be obtainable")
            helper.assertValueEqual(menu.carried.count, result.count, "normal click result count")
            helper.assertValueEqual(menu.getSlot(0).item.count, 1, "normal click must consume one input")
            menu.carried = ItemStack.EMPTY

            menu.clicked(1, 0, ContainerInput.QUICK_MOVE, player)

            helper.assertValueEqual(player.inventory.countItem(result.item), result.count, "shift-click must grant locked output")
            helper.assertTrue(menu.getSlot(0).item.isEmpty, "shift-click must consume the remaining input")
        } finally {
            ColorOverrides.applySynced(previousAssignments)
        }
    }

    @GameTest
    fun finishedProductsAndStoredItemsRemainRetrievableWhileLocked(helper: GameTestHelper) = withRestrictions(helper) { state, _ ->
        DyeColor.entries.forEach(state::removeUnlocked)
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        val furnace = FurnaceMenu(1, player.inventory)
        furnace.getSlot(0).set(ItemStack(Items.POTATO))
        furnace.getSlot(1).set(ItemStack(Items.CHARCOAL))
        furnace.getSlot(2).set(ItemStack(Items.CHARCOAL, 2))

        furnace.clicked(2, 0, ContainerInput.PICKUP, player)

        helper.assertTrue(furnace.carried.`is`(Items.CHARCOAL), "finished locked charcoal must remain retrievable")
        helper.assertValueEqual(furnace.carried.count, 2, "finished charcoal count")
        helper.assertValueEqual(furnace.getSlot(0).item.count, 1, "retrieving output must not affect locked new input")
        furnace.getSlot(2).set(ItemStack(Items.CHARCOAL, 3))
        furnace.carried = ItemStack.EMPTY
        furnace.clicked(2, 0, ContainerInput.QUICK_MOVE, player)
        helper.assertValueEqual(player.inventory.countItem(Items.CHARCOAL), 3, "finished output shift-click")

        val brewing = BrewingStandMenu(2, player.inventory)
        val potion = PotionContents.createItemStack(Items.POTION, Potions.HEALING)
        brewing.getSlot(0).set(potion.copy())
        brewing.getSlot(3).set(ItemStack(Items.NETHER_WART))
        brewing.clicked(0, 0, ContainerInput.PICKUP, player)
        helper.assertTrue(ItemStack.isSameItemSameComponents(brewing.carried, potion), "finished locked potion must remain retrievable")
        helper.assertValueEqual(brewing.getSlot(3).item.count, 1, "retrieving potion must preserve the next reagent")

        val chest = ChestMenu.oneRow(3, player.inventory)
        chest.getSlot(0).set(ItemStack(Items.DIAMOND, 4))
        chest.clicked(0, 0, ContainerInput.PICKUP, player)
        helper.assertTrue(chest.carried.`is`(Items.DIAMOND), "storage contents must remain retrievable")
        helper.assertValueEqual(chest.carried.count, 4, "stored item count")

        val stonecutter = StonecutterMenu(4, player.inventory)
        stonecutter.getSlot(0).set(ItemStack(Items.STONE))
        stonecutter.getSlot(2).set(ItemStack(Items.DIAMOND, 5))
        stonecutter.clicked(2, 0, ContainerInput.PICKUP, player)
        helper.assertTrue(stonecutter.carried.`is`(Items.DIAMOND), "processing screens must still allow player inventory pickup")
        helper.assertValueEqual(stonecutter.carried.count, 5, "player inventory item count")
    }

    @GameTest
    fun enchantmentRequiresBothTargetAndLapisColors(helper: GameTestHelper) = withRestrictions(helper) { state, _ ->
        helper.assertFalse(
            ColorLookup.colorOf(Items.IRON_SWORD) == ColorLookup.colorOf(Items.LAPIS_LAZULI),
            "test requires independently lockable target and currency colors",
        )
        for (lockedSlot in 0..1) {
            val player = helper.makeMockPlayer(GameType.SURVIVAL)
            player.experienceLevel = 50
            val menu = enchantmentWithOffers(helper, player)
            val lockedColor = ColorLookup.colorOf(menu.getSlot(lockedSlot).item)
            state.removeUnlocked(lockedColor)

            menu.slotsChanged(menu.getSlot(lockedSlot).container)

            assertNoEnchantmentOffers(helper, menu)
            helper.assertFalse(menu.clickMenuButton(player, 0), "locked slot $lockedSlot must reject enchanting")
            assertUnspentEnchantmentInputs(helper, menu, player)

            state.unlock(lockedColor)
            menu.slotsChanged(menu.getSlot(lockedSlot).container)
            val button = availableEnchantment(helper, menu)
            helper.assertTrue(menu.clickMenuButton(player, button), "unlocked slot $lockedSlot must allow enchanting")
            helper.assertTrue(EnchantmentHelper.hasAnyEnchantments(menu.getSlot(0).item), "allowed purchase must enchant the item")
            helper.assertValueEqual(menu.getSlot(1).item.count, 3 - button - 1, "enchanting must consume lapis")
            helper.assertValueEqual(player.experienceLevel, 50 - button - 1, "enchanting must consume experience")

            state.removeUnlocked(ColorLookup.colorOf(menu.getSlot(0).item))
            menu.clicked(0, 0, ContainerInput.PICKUP, player)
            helper.assertTrue(EnchantmentHelper.hasAnyEnchantments(menu.carried), "completed enchantments must remain retrievable")
            DyeColor.entries.forEach(state::unlock)
        }
    }

    @GameTest
    fun enchantingRechecksOffersAndHonorsDisabledRestriction(helper: GameTestHelper) = withRestrictions(helper) { state, restrictions ->
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        player.experienceLevel = 50
        val menu = enchantmentWithOffers(helper, player)
        for (lockedSlot in 0..1) {
            val button = availableEnchantment(helper, menu)
            val lockedColor = ColorLookup.colorOf(menu.getSlot(lockedSlot).item)
            state.removeUnlocked(lockedColor)

            helper.assertFalse(menu.clickMenuButton(player, button), "stale offer must reject relocked slot $lockedSlot")

            assertUnspentEnchantmentInputs(helper, menu, player)
            assertNoEnchantmentOffers(helper, menu)
            state.unlock(lockedColor)
            menu.slotsChanged(menu.getSlot(lockedSlot).container)
        }

        state.removeUnlocked(ColorLookup.colorOf(menu.getSlot(0).item))
        state.removeUnlocked(ColorLookup.colorOf(menu.getSlot(1).item))
        restrictions.enchant = false
        menu.slotsChanged(menu.getSlot(0).container)
        val button = availableEnchantment(helper, menu)
        helper.assertTrue(menu.clickMenuButton(player, button), "disabled enchant restriction must allow locked inputs")
        helper.assertTrue(EnchantmentHelper.hasAnyEnchantments(menu.getSlot(0).item), "disabled restriction must allow real enchanting")
        helper.assertValueEqual(menu.getSlot(1).item.count, 3 - button - 1, "disabled restriction lapis consumption")
        helper.assertValueEqual(player.experienceLevel, 50 - button - 1, "disabled restriction experience consumption")
    }

    private fun stonecutterWithResult(helper: GameTestHelper, player: Player): StonecutterMenu {
        val position = BlockPos(1, 1, 1)
        helper.setBlock(position, Blocks.STONECUTTER)
        val menu = StonecutterMenu(1, player.inventory, ContainerLevelAccess.create(helper.level, helper.absolutePos(position)))
        menu.getSlot(0).set(ItemStack(Items.STONE, 2))
        helper.assertTrue(menu.numberOfVisibleRecipes > 0, "stone must have stonecutting recipes")
        menu.clickMenuButton(player, 0)
        helper.assertFalse(menu.getSlot(1).item.isEmpty, "unlocked stone must expose a real recipe result")
        return menu
    }

    private fun enchantmentWithOffers(helper: GameTestHelper, player: Player): EnchantmentMenu {
        val position = BlockPos(1, 1, 1)
        helper.setBlock(position, Blocks.ENCHANTING_TABLE)
        val menu = EnchantmentMenu(1, player.inventory, ContainerLevelAccess.create(helper.level, helper.absolutePos(position)))
        menu.getSlot(0).set(ItemStack(Items.IRON_SWORD))
        menu.getSlot(1).set(ItemStack(Items.LAPIS_LAZULI, 3))
        availableEnchantment(helper, menu)
        return menu
    }

    private fun availableEnchantment(helper: GameTestHelper, menu: EnchantmentMenu): Int {
        val button = menu.costs.indices.firstOrNull { menu.costs[it] > 0 && menu.enchantClue[it] >= 0 }
        helper.assertTrue(button != null, "unlocked iron sword must have an available enchantment")
        return requireNotNull(button)
    }

    private fun assertNoEnchantmentOffers(helper: GameTestHelper, menu: EnchantmentMenu) {
        helper.assertTrue(menu.costs.all { it == 0 }, "locked inputs must hide enchantment costs")
        helper.assertTrue(menu.enchantClue.all { it == -1 }, "locked inputs must clear enchantment clues")
        helper.assertTrue(menu.levelClue.all { it == -1 }, "locked inputs must clear enchantment levels")
    }

    private fun assertUnspentEnchantmentInputs(helper: GameTestHelper, menu: EnchantmentMenu, player: Player) {
        helper.assertTrue(menu.getSlot(0).item.`is`(Items.IRON_SWORD), "rejected purchase must retain target item")
        helper.assertFalse(EnchantmentHelper.hasAnyEnchantments(menu.getSlot(0).item), "rejected purchase must not enchant target")
        helper.assertValueEqual(menu.getSlot(1).item.count, 3, "rejected purchase must retain lapis")
        helper.assertValueEqual(player.experienceLevel, 50, "rejected purchase must retain experience")
    }

    private fun withRestrictions(helper: GameTestHelper, test: (ColorProgressState, ModConfig.Restrictions) -> Unit) {
        val state = ColorProgressState.get(helper.level.server)
        val bossGuard = BossContentGuard(helper.level.server)
        val previousUnlocked = state.unlocked.toSet()
        val restrictions = AutoConfig.getConfigHolder(ModConfig::class.java).config.restrictions
        val previousCrafting = restrictions.crafting
        val previousEnchant = restrictions.enchant
        try {
            DyeColor.entries.forEach(state::unlock)
            restrictions.crafting = true
            restrictions.enchant = true
            test(state, restrictions)
            helper.succeed()
        } finally {
            DyeColor.entries.forEach(state::removeUnlocked)
            previousUnlocked.forEach(state::unlock)
            bossGuard.restore()
            restrictions.crafting = previousCrafting
            restrictions.enchant = previousEnchant
        }
    }
}
