package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.AnvilMenu
import net.minecraft.world.inventory.CartographyTableMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.GrindstoneMenu
import net.minecraft.world.inventory.LoomMenu
import net.minecraft.world.inventory.SmithingMenu
import net.minecraft.world.inventory.StonecutterMenu
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.MapItem
import net.minecraft.world.item.crafting.SingleRecipeInput
import net.minecraft.world.item.enchantment.Enchantments
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.restriction.RestrictionHooks
import net.yukulab.colorprogress.state.ColorProgressState
import net.yukulab.colorprogress.support.BossContentGuard

class FunctionalMenuRestrictionGameTest {
    @GameTest
    fun stonecuttingRequiresInputButAllowsLockedResult(helper: GameTestHelper) = withState(helper) {
        assignColors(Items.STONE to DyeColor.GRAY, Items.STONE_BRICKS to DyeColor.BLACK)
        val player = helper.makeMockServerPlayerInLevel()
        val menu = StonecutterMenu(1, player.inventory, helper.access(Blocks.STONECUTTER))

        fun selectBricks() {
            val recipeIndex = menu.visibleRecipes.entries().indexOfFirst {
                it.recipe().recipe().orElseThrow().value().assemble(SingleRecipeInput(menu.getSlot(0).item)).`is`(Items.STONE_BRICKS)
            }
            check(recipeIndex >= 0) { "Stone bricks stonecutting recipe must exist" }
            menu.clickMenuButton(player, recipeIndex)
        }

        val state = ColorProgressState.get(helper.level.server)
        state.removeUnlocked(DyeColor.GRAY)
        menu.getSlot(0).set(ItemStack(Items.STONE))
        selectBricks()
        helper.assertTrue(menu.getSlot(1).item.isEmpty, "Locked stone must not produce stone bricks")
        state.unlock(DyeColor.GRAY)
        selectBricks()
        helper.assertTrue(
            menu.getSlot(1).item.`is`(Items.STONE_BRICKS),
            "Unlock must allow reselecting the same recipe without replacing input",
        )

        assertInputGuards(
            helper,
            player,
            menu,
            listOf(ItemStack(Items.STONE)),
            Items.STONE_BRICKS,
        ) { selectBricks() }
    }

    @GameTest
    fun smithingChecksTemplateBaseAndAdditionButAllowsLockedResult(helper: GameTestHelper) = withState(helper) {
        assignColors(
            Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE to DyeColor.RED,
            Items.DIAMOND_SWORD to DyeColor.BLUE,
            Items.NETHERITE_INGOT to DyeColor.GREEN,
            Items.NETHERITE_SWORD to DyeColor.BLACK,
        )
        val player = helper.makeMockServerPlayerInLevel()
        val menu = SmithingMenu(1, player.inventory, helper.access(Blocks.SMITHING_TABLE))
        assertInputGuards(
            helper,
            player,
            menu,
            listOf(
                ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
                ItemStack(Items.DIAMOND_SWORD),
                ItemStack(Items.NETHERITE_INGOT),
            ),
            Items.NETHERITE_SWORD,
        )
    }

    @GameTest
    fun grindstoneChecksEitherInputAndRespectsCraftingSetting(helper: GameTestHelper) = withState(helper) {
        assignColors(Items.DIAMOND_SWORD to DyeColor.BLUE)
        val enchantment = helper.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING)
        for (inputIndex in 0..1) {
            val player = helper.makeMockServerPlayerInLevel()
            val menu = GrindstoneMenu(1, player.inventory, helper.access(Blocks.GRINDSTONE))
            val inputs = MutableList(2) { ItemStack.EMPTY }
            inputs[inputIndex] = ItemStack(Items.DIAMOND_SWORD).apply { enchant(enchantment, 1) }
            assertInputGuards(helper, player, menu, inputs, Items.DIAMOND_SWORD)
        }
    }

    @GameTest
    fun cartographyChecksMapAndAdditionalItem(helper: GameTestHelper) = withState(helper) {
        assignColors(Items.FILLED_MAP to DyeColor.BROWN, Items.PAPER to DyeColor.WHITE)
        val player = helper.makeMockServerPlayerInLevel()
        val menu = CartographyTableMenu(1, player.inventory, helper.access(Blocks.CARTOGRAPHY_TABLE))
        val map = MapItem.create(helper.level, 0, 0, 0, true, false)
        assertInputGuards(helper, player, menu, listOf(map, ItemStack(Items.PAPER)), Items.FILLED_MAP)
    }

    @GameTest
    fun loomChecksBannerDyeAndReusablePattern(helper: GameTestHelper) = withState(helper) {
        val whiteBanner = Items.BANNER.pick(DyeColor.WHITE)
        val redDye = Items.DYE.pick(DyeColor.RED)
        assignColors(
            whiteBanner to DyeColor.WHITE,
            redDye to DyeColor.RED,
            Items.FLOWER_BANNER_PATTERN to DyeColor.GREEN,
        )
        val player = helper.makeMockServerPlayerInLevel()
        val menu = LoomMenu(1, player.inventory, helper.access(Blocks.LOOM))
        assertInputGuards(
            helper,
            player,
            menu,
            listOf(ItemStack(whiteBanner), ItemStack(redDye), ItemStack(Items.FLOWER_BANNER_PATTERN)),
            whiteBanner,
        )
        helper.assertValueEqual(menu.getSlot(2).item.count, 1, "Loom must retain its reusable banner pattern")
    }

    @GameTest
    fun anvilChecksRepairTargetAndMaterialAndRespectsEnchantSetting(helper: GameTestHelper) = withState(helper) {
        assignColors(Items.DIAMOND_SWORD to DyeColor.BLUE, Items.DIAMOND to DyeColor.WHITE)
        val player = helper.makeMockServerPlayerInLevel()
        player.giveExperienceLevels(100)
        val menu = AnvilMenu(1, player.inventory, helper.access(Blocks.ANVIL))
        val sword = ItemStack(Items.DIAMOND_SWORD).apply { damageValue = 100 }
        assertInputGuards(helper, player, menu, listOf(sword, ItemStack(Items.DIAMOND)), Items.DIAMOND_SWORD, enchant = true)
    }

    private fun assertInputGuards(
        helper: GameTestHelper,
        player: ServerPlayer,
        menu: AbstractContainerMenu,
        inputs: List<ItemStack>,
        expectedResult: Item,
        enchant: Boolean = false,
        selectResult: () -> Unit = {},
    ) {
        val state = ColorProgressState.get(helper.level.server)
        val restrictions = AutoConfig.getConfigHolder(ModConfig::class.java).config.restrictions
        val inputColors = inputs.filterNot { it.isEmpty }.map(ColorLookup::colorOf).toSet()
        inputColors.forEach(state::unlock)
        val resultIndex = inputs.size

        fun refresh() {
            inputs.indices.forEach { menu.getSlot(it).set(ItemStack.EMPTY) }
            inputs.forEachIndexed { index, input -> menu.getSlot(index).set(input.copy()) }
            selectResult()
        }

        refresh()
        helper.assertTrue(menu.getSlot(resultIndex).item.`is`(expectedResult), "Unlocked inputs must produce a valid result")
        inputs.forEachIndexed { inputIndex, input ->
            if (!input.isEmpty) {
                val inputColor = ColorLookup.colorOf(input)
                state.removeUnlocked(inputColor)
                refresh()
                helper.assertTrue(menu.getSlot(resultIndex).item.isEmpty, "Locked input slot $inputIndex must hide the result")
                menu.clicked(resultIndex, 0, ContainerInput.PICKUP, player)
                helper.assertTrue(menu.carried.isEmpty, "Locked input slot $inputIndex must not give an item")
                inputs.forEachIndexed { index, original ->
                    helper.assertValueEqual(
                        menu.getSlot(index).item.count,
                        original.count,
                        "Rejected processing must preserve input slot $index",
                    )
                }
                state.unlock(inputColor)
                refresh()
                helper.assertTrue(
                    menu.getSlot(resultIndex).item.`is`(expectedResult),
                    "Unlocking input slot $inputIndex must restore the result",
                )
            }
        }

        inputColors.forEach(state::removeUnlocked)
        if (enchant) restrictions.enchant = false else restrictions.crafting = false
        refresh()
        helper.assertTrue(menu.getSlot(resultIndex).item.`is`(expectedResult), "Disabled restriction must allow locked inputs")
        if (enchant) restrictions.enchant = true else restrictions.crafting = true
        inputColors.forEach(state::unlock)

        val resultColor = ColorLookup.colorOf(expectedResult)
        if (resultColor !in inputColors) state.removeUnlocked(resultColor)
        refresh()
        menu.clicked(resultIndex, 0, ContainerInput.PICKUP, player)
        helper.assertTrue(
            menu.carried.`is`(expectedResult),
            "Valid processing must let the player take its result, including locked result colors",
        )
    }

    private fun assignColors(vararg assignments: Pair<Item, DyeColor>) {
        ColorOverrides.applySynced(
            ColorOverrides.entries() + assignments.associate { (item, color) ->
                BuiltInRegistries.ITEM.getKey(item) to color
            },
        )
    }

    private fun GameTestHelper.access(block: Block): ContainerLevelAccess {
        val pos = BlockPos(1, 1, 1)
        setBlock(pos, block)
        return ContainerLevelAccess.create(level, absolutePos(pos))
    }

    private inline fun withState(helper: GameTestHelper, action: () -> Unit) {
        val state = ColorProgressState.get(helper.level.server)
        val previousUnlocked = state.unlocked.toSet()
        val bossGuard = BossContentGuard(helper.level.server)
        val previousAssignments = ColorOverrides.entries()
        val restrictions = AutoConfig.getConfigHolder(ModConfig::class.java).config.restrictions
        val previousCrafting = restrictions.crafting
        val previousEnchant = restrictions.enchant
        RestrictionHooks.bindServer(helper.level.server)
        try {
            restrictions.crafting = true
            restrictions.enchant = true
            DyeColor.entries.forEach(state::unlock)
            action()
            helper.succeed()
        } finally {
            DyeColor.entries.forEach(state::removeUnlocked)
            previousUnlocked.forEach(state::unlock)
            bossGuard.restore()
            ColorOverrides.applySynced(previousAssignments)
            restrictions.crafting = previousCrafting
            restrictions.enchant = previousEnchant
        }
    }
}
