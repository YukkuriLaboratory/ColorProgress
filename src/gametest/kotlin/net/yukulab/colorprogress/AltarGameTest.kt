package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.altar.AltarBlock
import net.yukulab.colorprogress.altar.AltarBlockEntity
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState

class AltarGameTest {
    @GameTest(maxTicks = 100)
    fun finalColorOfferingRemovesFoxAndCompletedPlacementIsFoxless(helper: GameTestHelper) {
        val server = helper.level.server
        val state = ColorProgressState.get(server)
        val previousUnlocked = state.unlocked.toSet()
        val previousOffered = state.offered.mapValues { it.value.toSet() }
        val previousPos = state.altarPos
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val previousRequired = config.requiredTypesPerColor.toMap()
        try {
            DyeColor.entries.forEach {
                state.removeUnlocked(it)
                state.removeOffered(it)
                config.requiredTypesPerColor[it.getName()] = 1
            }
            val position = BlockPos(1, 1, 1)
            val absolute = helper.absolutePos(position)
            helper.setBlock(position, ModBlocks.ALTAR)
            state.setAltarPos(absolute)
            check(helper.getBlockState(position).getValue(AltarBlock.FOX))
            val altar = helper.getBlockEntity(position, AltarBlockEntity::class.java)

            @Suppress("DEPRECATION")
            val player = helper.makeMockServerPlayerInLevel()
            val menu = AltarMenu(5, player.inventory, altar)
            DyeColor.entries.forEachIndexed { index, color ->
                val item = BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:${color.getName()}_wool"))
                check(ColorLookup.colorOf(ItemStack(item)) == color)
                altar.container.setItem(0, ItemStack(item))
                check(menu.clickMenuButton(player, 0))
                check(color in state.unlocked)
                check(altar.container.getItem(0).isEmpty)
                check(helper.getBlockState(position).getValue(AltarBlock.FOX) == (index < 15)) {
                    "FOX must remain until the final color, then become false (color=$color)"
                }
            }
            val source = server.createCommandSourceStack().withLevel(helper.level)
            fun command(action: String, pos: BlockPos) = server.commands.performPrefixedCommand(
                source,
                "colorprogress altar $action ${pos.x} ${pos.y} ${pos.z}",
            )
            val latePosition = BlockPos(2, 1, 1)
            val lateAbsolute = helper.absolutePos(latePosition)
            command("place", lateAbsolute)
            check(state.altarPos == lateAbsolute)
            check(!helper.getBlockState(latePosition).getValue(AltarBlock.FOX))
            command("remove", absolute)
            check(state.altarPos == lateAbsolute) { "Removing another altar must not clear the tracked position" }
            command("remove", lateAbsolute)
            check(state.altarPos == null)
            DyeColor.entries.forEach(state::removeUnlocked)
            command("place", lateAbsolute)
            check(helper.getBlockState(latePosition).getValue(AltarBlock.FOX))
            check(state.altarPos == lateAbsolute)
            helper.succeed()
        } finally {
            DyeColor.entries.forEach {
                state.removeUnlocked(it)
                state.removeOffered(it)
            }
            previousUnlocked.forEach(state::unlock)
            previousOffered.forEach { (color, ids) -> ids.forEach { state.addOffered(color, it) } }
            state.setAltarPos(previousPos)
            config.requiredTypesPerColor.clear()
            config.requiredTypesPerColor.putAll(previousRequired)
        }
    }

    @GameTest(maxTicks = 100)
    fun offeringFirstWhiteTypeConsumesStackWithoutUnlocking(helper: GameTestHelper) = withWhiteRequirement(helper) { player, altar, state ->
        altar.container.setItem(0, ItemStack(Items.SNOW_BLOCK))

        val handled = AltarMenu(1, player.inventory, altar).clickMenuButton(player, 0)

        check(handled)
        check(altar.container.getItem(0).isEmpty)
        check(BuiltInRegistries.ITEM.getKey(Items.SNOW_BLOCK) in state.offered.getValue(DyeColor.WHITE))
        check(DyeColor.WHITE !in state.unlocked)
    }

    @GameTest(maxTicks = 100)
    fun offeringSecondWhiteTypeUnlocksWhite(helper: GameTestHelper) = withWhiteRequirement(helper) { player, altar, state ->
        state.addOffered(DyeColor.WHITE, BuiltInRegistries.ITEM.getKey(Items.SNOW_BLOCK))
        altar.container.setItem(0, ItemStack(Items.QUARTZ_BLOCK))

        AltarMenu(2, player.inventory, altar).clickMenuButton(player, 0)

        check(altar.container.getItem(0).isEmpty)
        check(DyeColor.WHITE in state.unlocked)
    }

    @GameTest(maxTicks = 100)
    fun duplicateWhiteTypeIsRejectedWithoutConsumption(helper: GameTestHelper) = withWhiteRequirement(helper) { player, altar, state ->
        val snowBlockId = BuiltInRegistries.ITEM.getKey(Items.SNOW_BLOCK)
        state.addOffered(DyeColor.WHITE, snowBlockId)
        altar.container.setItem(0, ItemStack(Items.SNOW_BLOCK, 3))

        AltarMenu(3, player.inventory, altar).clickMenuButton(player, 0)

        check(altar.container.getItem(0).count == 3)
        check(state.offered.getValue(DyeColor.WHITE) == setOf(snowBlockId))
        check(DyeColor.WHITE !in state.unlocked)
    }

    @GameTest(maxTicks = 100)
    fun alreadyUnlockedWhiteIsRejectedWithoutConsumption(helper: GameTestHelper) = withWhiteRequirement(helper) { player, altar, state ->
        state.unlock(DyeColor.WHITE)
        altar.container.setItem(0, ItemStack(Items.SNOW_BLOCK, 2))

        AltarMenu(4, player.inventory, altar).clickMenuButton(player, 0)

        check(altar.container.getItem(0).count == 2)
        check(state.offered[DyeColor.WHITE].isNullOrEmpty())
    }

    @GameTest(maxTicks = 100)
    fun altarMenuOpensWhileColorsAreLocked(helper: GameTestHelper) {
        val level = helper.level
        val position = BlockPos(1, 1, 1)
        helper.setBlock(position, ModBlocks.ALTAR)
        val altarState = helper.getBlockState(position)
        val state = ColorProgressState.get(level.server)
        state.removeUnlocked(ColorLookup.colorOf(altarState))
        state.removeUnlocked(ColorLookup.colorOf(ItemStack(Items.COAL)))

        @Suppress("DEPRECATION")
        val player = helper.makeMockServerPlayerInLevel()
        val hit =
            BlockHitResult(
                Vec3.atCenterOf(helper.absolutePos(position)),
                Direction.UP,
                helper.absolutePos(position),
                false,
            )
        val initialMenu = player.containerMenu

        altarState.useWithoutItem(level, player, hit)
        helper.assertTrue(player.containerMenu !== initialMenu, "altar must open even while its color is locked")
        player.closeContainer()

        val coal = ItemStack(Items.COAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, coal)
        player.gameMode.useItemOn(player, level, coal, InteractionHand.MAIN_HAND, hit)
        helper.assertTrue(
            player.containerMenu !== initialMenu,
            "altar must open even when holding a locked non-block item",
        )
        helper.succeed()
    }

    @GameTest(maxTicks = 100)
    fun altarCannotBeMined(helper: GameTestHelper) {
        val position = BlockPos(1, 1, 1)
        helper.setBlock(position, ModBlocks.ALTAR)

        @Suppress("DEPRECATION")
        val player = helper.makeMockServerPlayerInLevel()
        val state = helper.getBlockState(position)

        val destroySpeed = state.getDestroySpeed(helper.level, position)
        check(destroySpeed == -1.0F) { "Altar is not configured as unbreakable (destroySpeed=$destroySpeed)" }
        check(state.getDestroyProgress(player, helper.level, position) == 0.0F) { "Mining progress advanced on the altar" }
        helper.succeed()
    }

    private fun withWhiteRequirement(helper: GameTestHelper, test: (ServerPlayer, AltarBlockEntity, ColorProgressState) -> Unit) {
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val previousRequired = config.requiredTypesPerColor[DyeColor.WHITE.getName()]
        val state = ColorProgressState.get(helper.level.server)
        state.removeUnlocked(DyeColor.WHITE)
        state.removeOffered(DyeColor.WHITE)
        config.requiredTypesPerColor[DyeColor.WHITE.getName()] = 2

        try {
            val position = BlockPos(1, 1, 1)
            helper.setBlock(position, ModBlocks.ALTAR)
            val altar = helper.getBlockEntity(position, AltarBlockEntity::class.java)

            @Suppress("DEPRECATION")
            val player = helper.makeMockServerPlayerInLevel()
            test(player, altar, state)
            helper.succeed()
        } finally {
            state.removeUnlocked(DyeColor.WHITE)
            state.removeOffered(DyeColor.WHITE)
            if (previousRequired == null) {
                config.requiredTypesPerColor.remove(DyeColor.WHITE.getName())
            } else {
                config.requiredTypesPerColor[DyeColor.WHITE.getName()] = previousRequired
            }
        }
    }
}
