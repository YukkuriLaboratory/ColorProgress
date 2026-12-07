package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.component.DataComponents
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.world.inventory.BrewingStandMenu
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.item.alchemy.Potions
import net.minecraft.world.item.crafting.CampfireCookingRecipe
import net.minecraft.world.item.crafting.RecipeManager
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.item.crafting.SingleRecipeInput
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity
import net.minecraft.world.level.block.entity.CampfireBlockEntity
import net.minecraft.world.level.block.entity.CrafterBlockEntity
import net.minecraft.world.level.block.entity.HopperBlockEntity
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.state.ColorProgressState
import net.yukulab.colorprogress.support.BossContentGuard

class ProcessingBlockRestrictionGameTest {
    @GameTest
    fun furnaceFamilyRequiresInputUnlockEvenAfterHopperInsertion(helper: GameTestHelper) = withRestrictions(helper) { state, _ ->
        listOf(
            Triple(Blocks.FURNACE, Items.POTATO, Items.BAKED_POTATO),
            Triple(Blocks.SMOKER, Items.POTATO, Items.BAKED_POTATO),
            Triple(Blocks.BLAST_FURNACE, Items.RAW_IRON, Items.IRON_INGOT),
        ).forEach { (block, input, output) ->
            DyeColor.entries.forEach(state::unlock)
            val furnace = furnace(helper, block)
            state.removeUnlocked(ColorLookup.colorOf(input))
            helper.assertTrue(
                HopperBlockEntity.addItem(null, furnace, ItemStack(input), Direction.UP).isEmpty,
                "hopper may insert locked materials for later processing",
            )
            furnace.setItem(1, ItemStack(Items.OAK_PLANKS, 2))
            tickFurnace(helper, furnace, 220)
            helper.assertTrue(furnace.getItem(2).isEmpty, "$block must not process a locked input")
            helper.assertValueEqual(furnace.getItem(0).count, 1, "$block must keep its locked input")
            helper.assertValueEqual(furnace.getItem(1).count, 2, "$block must not light for a locked input")
            state.unlock(ColorLookup.colorOf(input))
            tickFurnace(helper, furnace, 220)
            helper.assertTrue(furnace.getItem(2).`is`(output), "$block must resume after input unlock")
        }
    }

    @GameTest
    fun furnaceFuelAndMaterialRestrictionsAreIndependent(helper: GameTestHelper) = withRestrictions(helper) { state, config ->
        val furnace = furnace(helper, Blocks.FURNACE)
        furnace.setItem(0, ItemStack(Items.OAK_LOG, 2))
        furnace.setItem(1, ItemStack(Items.CHARCOAL, 2))
        state.removeUnlocked(ColorLookup.colorOf(Items.CHARCOAL))
        tickFurnace(helper, furnace, 220)
        helper.assertTrue(furnace.getItem(2).isEmpty, "locked charcoal must not start smelting")
        helper.assertValueEqual(furnace.getItem(1).count, 2, "locked fuel must not be consumed")

        config.restrictions.fuel = false
        tickFurnace(helper, furnace, 220)
        helper.assertTrue(furnace.getItem(2).`is`(Items.CHARCOAL), "fuel toggle must restore normal burning")

        furnace.setItem(2, ItemStack.EMPTY)
        state.removeUnlocked(ColorLookup.colorOf(Items.OAK_LOG))
        tickFurnace(helper, furnace, 220)
        helper.assertTrue(furnace.getItem(2).isEmpty, "burning furnace must stop processing a relocked material")
        helper.assertValueEqual(furnace.getItem(0).count, 1, "relocked material must remain intact")
        config.restrictions.crafting = false
        tickFurnace(helper, furnace, 220)
        helper.assertTrue(furnace.getItem(2).`is`(Items.CHARCOAL), "crafting toggle must restore smelting")
    }

    @GameTest
    fun unlockedLogsProduceAndReleaseLockedCharcoal(helper: GameTestHelper) = withRestrictions(helper) { state, _ ->
        val furnace = furnace(helper, Blocks.FURNACE)
        state.removeUnlocked(ColorLookup.colorOf(Items.CHARCOAL))
        furnace.setItem(0, ItemStack(Items.OAK_LOG))
        furnace.setItem(1, ItemStack(Items.OAK_PLANKS))
        tickFurnace(helper, furnace, 220)
        helper.assertTrue(furnace.getItem(2).`is`(Items.CHARCOAL), "locked output color must not prevent smelting")
        val player = helper.makeMockServerPlayerInLevel()
        val menu = requireNotNull(furnace.createMenu(1, player.inventory, player))
        val taken = menu.getSlot(2).tryRemove(1, 1, player).orElse(ItemStack.EMPTY)
        helper.assertTrue(taken.`is`(Items.CHARCOAL), "locked charcoal output must be removable")
    }

    @GameTest
    fun lockedFuelRemainderDoesNotStopSmelting(helper: GameTestHelper) = withRestrictions(helper) { state, _ ->
        val furnace = furnace(helper, Blocks.FURNACE)
        state.removeUnlocked(ColorLookup.colorOf(Items.BUCKET))
        state.unlock(ColorLookup.colorOf(Items.LAVA_BUCKET))
        state.unlock(ColorLookup.colorOf(Items.OAK_LOG))
        helper.assertFalse(ColorLookup.colorOf(Items.BUCKET) in state.unlocked, "empty bucket fixture must remain locked")
        furnace.setItem(0, ItemStack(Items.OAK_LOG))
        furnace.setItem(1, ItemStack(Items.LAVA_BUCKET))
        tickFurnace(helper, furnace, 220)
        helper.assertTrue(furnace.getItem(2).`is`(Items.CHARCOAL), "locked empty bucket remainder must not stop burning lava")
        helper.assertTrue(furnace.getItem(1).`is`(Items.BUCKET), "lava fuel must leave an empty bucket")
        val player = helper.makeMockServerPlayerInLevel()
        val menu = requireNotNull(furnace.createMenu(1, player.inventory, player))
        val taken = menu.getSlot(1).tryRemove(1, 1, player).orElse(ItemStack.EMPTY)
        helper.assertTrue(taken.`is`(Items.BUCKET), "locked fuel remainder must be removable")
    }

    @GameTest
    fun brewingRequiresBothBottleAndReagentUnlocks(helper: GameTestHelper) = withRestrictions(helper) { state, _ ->
        val (stand, menu) = brewingStand(helper)
        val water = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD)
        stand.setItem(0, water)
        stand.setItem(3, ItemStack(Items.SUGAR))
        stand.setItem(4, ItemStack(Items.BLAZE_POWDER))

        state.removeUnlocked(ColorLookup.colorOf(water))
        tickBrewing(helper, stand, 420)
        helper.assertValueEqual(menu.brewingTicks, 0, "locked bottle must not begin brewing")
        helper.assertValueEqual(stand.getItem(3).count, 1, "locked bottle must preserve reagent")

        state.unlock(ColorLookup.colorOf(water))
        state.removeUnlocked(ColorLookup.colorOf(Items.SUGAR))
        tickBrewing(helper, stand, 420)
        helper.assertValueEqual(menu.brewingTicks, 0, "locked reagent must not begin brewing")
        helper.assertValueEqual(stand.getItem(3).count, 1, "locked reagent must remain intact")

        state.unlock(ColorLookup.colorOf(Items.SUGAR))
        tickBrewing(helper, stand, 1)
        helper.assertTrue(menu.brewingTicks > 0, "unlocked bottle and reagent must begin brewing")
        state.removeUnlocked(ColorLookup.colorOf(Items.SUGAR))
        tickBrewing(helper, stand, 420)
        helper.assertValueEqual(menu.brewingTicks, 0, "relocking a reagent must cancel active brewing")
        helper.assertValueEqual(stand.getItem(3).count, 1, "relocking must not consume reagent")
        state.unlock(ColorLookup.colorOf(Items.SUGAR))
        tickBrewing(helper, stand, 420)
        helper.assertTrue(
            requireNotNull(stand.getItem(0).get(DataComponents.POTION_CONTENTS)).`is`(Potions.SWIFTNESS),
            "brewing must resume after unlocking",
        )
    }

    @GameTest
    fun brewingFuelIsNotConsumedWhileLocked(helper: GameTestHelper) = withRestrictions(helper) { state, config ->
        val (stand, menu) = brewingStand(helper)
        stand.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD))
        stand.setItem(3, ItemStack(Items.SUGAR))
        stand.setItem(4, ItemStack(Items.BLAZE_POWDER, 2))
        state.removeUnlocked(ColorLookup.colorOf(Items.BLAZE_POWDER))
        tickBrewing(helper, stand, 420)
        helper.assertValueEqual(stand.getItem(4).count, 2, "locked brewing fuel must not be consumed")
        helper.assertValueEqual(menu.fuel, 0, "locked brewing fuel must not add charges")
        helper.assertValueEqual(menu.brewingTicks, 0, "locked fuel must not begin brewing")
        config.restrictions.fuel = false
        tickBrewing(helper, stand, 420)
        helper.assertTrue(stand.getItem(3).isEmpty, "fuel toggle must restore brewing")
        helper.assertValueEqual(stand.getItem(4).count, 1, "allowed brewing must consume one fuel")
    }

    @GameTest
    fun brewingCanProduceAndReleaseLockedPotion(helper: GameTestHelper) = withRestrictions(helper) { state, _ ->
        val (stand, menu) = brewingStand(helper)
        val input = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD)
        val output = PotionContents.createItemStack(Items.POTION, Potions.HEALING)
        state.removeUnlocked(ColorLookup.colorOf(output))
        state.unlock(ColorLookup.colorOf(input))
        state.unlock(ColorLookup.colorOf(Items.GLISTERING_MELON_SLICE))
        state.unlock(ColorLookup.colorOf(Items.BLAZE_POWDER))
        helper.assertFalse(ColorLookup.colorOf(output) in state.unlocked, "healing output must remain locked")
        stand.setItem(0, input)
        stand.setItem(3, ItemStack(Items.GLISTERING_MELON_SLICE))
        stand.setItem(4, ItemStack(Items.BLAZE_POWDER))
        tickBrewing(helper, stand, 420)
        helper.assertTrue(
            requireNotNull(stand.getItem(0).get(DataComponents.POTION_CONTENTS)).`is`(Potions.HEALING),
            "locked output color must not prevent brewing",
        )
        val player = helper.makeMockServerPlayerInLevel()
        val taken = menu.getSlot(0).tryRemove(1, 1, player).orElse(ItemStack.EMPTY)
        helper.assertFalse(taken.isEmpty, "locked potion output must be removable")
    }

    @GameTest
    fun craftingToggleRestoresBrewingForLockedInputs(helper: GameTestHelper) = withRestrictions(helper) { state, config ->
        val (stand, _) = brewingStand(helper)
        stand.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.AWKWARD))
        stand.setItem(3, ItemStack(Items.SUGAR))
        stand.setItem(4, ItemStack(Items.BLAZE_POWDER))
        state.removeUnlocked(ColorLookup.colorOf(Items.SUGAR))
        config.restrictions.crafting = false
        tickBrewing(helper, stand, 420)
        helper.assertTrue(stand.getItem(3).isEmpty, "crafting toggle must restore brewing with locked reagent")
    }

    @GameTest
    fun crafterChecksInputsButAllowsLockedOutputAndRecipeExemptions(helper: GameTestHelper) = withRestrictions(helper) { state, config ->
        val position = BlockPos(1, 1, 1)
        helper.setBlock(position, Blocks.CRAFTER)
        val crafter = helper.level.getBlockEntity(helper.absolutePos(position)) as CrafterBlockEntity
        val inputColor = ColorLookup.colorOf(Items.BIRCH_PLANKS)
        val outputColor = ColorLookup.colorOf(Items.STICK)
        helper.assertFalse(inputColor == outputColor, "crafter fixture must use different input and output colors")
        crafter.setItem(0, ItemStack(Items.BIRCH_PLANKS))
        crafter.setItem(3, ItemStack(Items.BIRCH_PLANKS))
        state.removeUnlocked(inputColor)
        crafter.blockState.tick(helper.level, crafter.blockPos, helper.level.random)
        helper.assertValueEqual(crafter.getItem(0).count, 1, "locked crafter input must not be consumed")
        helper.assertValueEqual(crafter.getItem(3).count, 1, "all locked crafter inputs must remain intact")

        state.unlock(inputColor)
        state.removeUnlocked(outputColor)
        crafter.blockState.tick(helper.level, crafter.blockPos, helper.level.random)
        helper.assertTrue(crafter.getItem(0).isEmpty, "unlocked crafter inputs must be consumed")
        helper.assertItemEntityPresent(Items.STICK, position, 2.0)

        crafter.setItem(0, ItemStack(Items.BIRCH_PLANKS))
        crafter.setItem(3, ItemStack(Items.BIRCH_PLANKS))
        state.removeUnlocked(inputColor)
        config.craftingExemptRecipes = mutableListOf("minecraft:stick")
        crafter.blockState.tick(helper.level, crafter.blockPos, helper.level.random)
        helper.assertTrue(crafter.getItem(0).isEmpty, "exempt crafter recipe must accept locked input")

        crafter.setItem(0, ItemStack(Items.BIRCH_PLANKS))
        crafter.setItem(3, ItemStack(Items.BIRCH_PLANKS))
        config.craftingExemptRecipes = mutableListOf()
        config.restrictions.crafting = false
        crafter.blockState.tick(helper.level, crafter.blockPos, helper.level.random)
        helper.assertTrue(crafter.getItem(0).isEmpty, "crafting toggle must restore automatic crafting")
    }

    @GameTest
    fun campfiresPauseLockedInputsAndReleaseLockedOutputs(helper: GameTestHelper) = withRestrictions(helper) { state, config ->
        listOf(Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE).forEach { block ->
            DyeColor.entries.forEach(state::unlock)
            val position = BlockPos(1, 1, 1)
            helper.setBlock(position, block)
            val campfire = helper.level.getBlockEntity(helper.absolutePos(position)) as CampfireBlockEntity
            val input = ItemStack(Items.POTATO)
            helper.assertTrue(campfire.placeFood(helper.level, null, input), "campfire must accept cooking input")
            state.removeUnlocked(ColorLookup.colorOf(Items.POTATO))
            tickCampfire(helper, campfire, 620)
            helper.assertTrue(campfire.items[0].`is`(Items.POTATO), "locked campfire input must not cook")
            state.unlock(ColorLookup.colorOf(Items.POTATO))
            state.removeUnlocked(ColorLookup.colorOf(Items.BAKED_POTATO))
            tickCampfire(helper, campfire, 620)
            helper.assertTrue(campfire.items[0].isEmpty, "unlocked campfire input must cook")
            helper.assertItemEntityPresent(Items.BAKED_POTATO, position, 1.0)

            campfire.placeFood(helper.level, null, ItemStack(Items.POTATO))
            state.removeUnlocked(ColorLookup.colorOf(Items.POTATO))
            config.restrictions.crafting = false
            tickCampfire(helper, campfire, 620)
            helper.assertTrue(campfire.items[0].isEmpty, "crafting toggle must restore campfire cooking")
            config.restrictions.crafting = true
        }
    }

    private fun furnace(helper: GameTestHelper, block: Block): AbstractFurnaceBlockEntity {
        val position = BlockPos(1, 1, 1)
        helper.setBlock(position, block)
        return helper.level.getBlockEntity(helper.absolutePos(position)) as AbstractFurnaceBlockEntity
    }

    private fun brewingStand(helper: GameTestHelper): Pair<BrewingStandBlockEntity, BrewingStandMenu> {
        val position = BlockPos(1, 1, 1)
        helper.setBlock(position, Blocks.BREWING_STAND)
        val stand = helper.level.getBlockEntity(helper.absolutePos(position)) as BrewingStandBlockEntity
        val player = helper.makeMockServerPlayerInLevel()
        val menu = requireNotNull(stand.createMenu(1, player.inventory, player)) as BrewingStandMenu
        return stand to menu
    }

    private fun tickFurnace(helper: GameTestHelper, furnace: AbstractFurnaceBlockEntity, count: Int) {
        repeat(count) {
            AbstractFurnaceBlockEntity.serverTick(helper.level, furnace.blockPos, furnace.blockState, furnace)
        }
    }

    private fun tickBrewing(helper: GameTestHelper, stand: BrewingStandBlockEntity, count: Int) {
        repeat(count) {
            BrewingStandBlockEntity.serverTick(helper.level, stand.blockPos, stand.blockState, stand)
        }
    }

    private fun tickCampfire(helper: GameTestHelper, campfire: CampfireBlockEntity, count: Int) {
        val recipes: RecipeManager.CachedCheck<SingleRecipeInput, CampfireCookingRecipe> = RecipeManager.createCheck(
            RecipeType.CAMPFIRE_COOKING,
        )
        repeat(count) {
            CampfireBlockEntity.cookTick(helper.level, campfire.blockPos, campfire.blockState, campfire, recipes)
        }
    }

    private fun withRestrictions(helper: GameTestHelper, action: (ColorProgressState, ModConfig) -> Unit) {
        val state = ColorProgressState.get(helper.level.server)
        val bossGuard = BossContentGuard(helper.level.server)
        val unlocked = state.unlocked.toSet()
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val crafting = config.restrictions.crafting
        val fuel = config.restrictions.fuel
        val exemptions = config.craftingExemptRecipes
        val assignments = ColorOverrides.entries()
        try {
            ColorOverrides.applySynced(
                assignments +
                    mapOf(
                        Identifier.withDefaultNamespace("potato") to DyeColor.YELLOW,
                        Identifier.withDefaultNamespace("baked_potato") to DyeColor.BROWN,
                        Identifier.withDefaultNamespace("birch_planks") to DyeColor.WHITE,
                        Identifier.withDefaultNamespace("sugar") to DyeColor.WHITE,
                        Identifier.withDefaultNamespace("glistering_melon_slice") to DyeColor.YELLOW,
                        Identifier.withDefaultNamespace("lava_bucket") to DyeColor.ORANGE,
                        Identifier.withDefaultNamespace("bucket") to DyeColor.GRAY,
                    ),
            )
            DyeColor.entries.forEach(state::unlock)
            config.restrictions.crafting = true
            config.restrictions.fuel = true
            config.craftingExemptRecipes = mutableListOf()
            action(state, config)
            helper.succeed()
        } finally {
            DyeColor.entries.forEach(state::removeUnlocked)
            unlocked.forEach(state::unlock)
            bossGuard.restore()
            config.restrictions.crafting = crafting
            config.restrictions.fuel = fuel
            config.craftingExemptRecipes = exemptions
            ColorOverrides.applySynced(assignments)
        }
    }
}
