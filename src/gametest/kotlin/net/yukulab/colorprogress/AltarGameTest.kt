package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.altar.AltarBlock
import net.yukulab.colorprogress.altar.AltarBlockEntity
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState
import java.util.Optional

class AltarGameTest {
    @GameTest
    fun sameIdDifferentPotionContentsDeduplicateWithinColorOnly(helper: GameTestHelper) {
        val state = ColorProgressState.get(helper.level.server)
        val previousUnlocked = state.unlocked.toSet()
        val previousOffered = state.offered.mapValues { it.value.toList() }
        val previousOfferedNames = state.offeredNames.mapValues { (_, names) -> names.toMap() }
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val saved = config.requiredTypesPerColor.copy()
        try {
            DyeColor.entries.forEach {
                state.removeUnlocked(it)
                state.removeOffered(it)
                config.requiredTypesPerColor.set(it, 16)
            }
            val position = BlockPos(1, 1, 1)
            helper.setBlock(position, ModBlocks.ALTAR)
            val altar = helper.getBlockEntity(position, AltarBlockEntity::class.java)
            val player = helper.makeMockServerPlayerInLevel()
            val menu = AltarMenu(6, player.inventory, altar)
            val id = BuiltInRegistries.ITEM.getKey(Items.POTION)
            fun offer(rgb: Int): ItemStack {
                val stack = ItemStack(Items.POTION)
                stack.set(DataComponents.POTION_CONTENTS, PotionContents(Optional.empty(), Optional.of(rgb), emptyList(), Optional.empty()))
                altar.container.setItem(0, stack)
                println("Potion altar evidence: rgb=${rgb.toString(16)} before=${stack.count} color=${ColorLookup.colorOf(stack)}")
                check(menu.clickMenuButton(player, 0))
                println("Potion altar evidence: after=${altar.container.getItem(0).count} offered=${state.offered}")
                return altar.container.getItem(0)
            }
            check(offer(0xB02E26).isEmpty)
            check(state.offered[DyeColor.RED] == listOf(id)) { "Red potion must contribute to RED, not GRAY: ${state.offered}" }
            val storedName = checkNotNull(state.offeredNames[DyeColor.RED]?.getValue(id)) {
                "offered potion must keep its display name: ${state.offeredNames}"
            }
            check(storedName.string.isNotEmpty()) { "stored potion display name must not be blank" }
            println("Potion altar evidence: storedName=${storedName.string}")
            check(offer(0xB02E27).count == 1) { "Same id with different red contents must not be consumed" }
            check(state.offered[DyeColor.RED] == listOf(id))
            check(offer(0x3C44AA).isEmpty) { "Same id with blue contents must be accepted" }
            check(state.offered[DyeColor.BLUE] == listOf(id))
            check(state.offeredNames[DyeColor.RED]?.getValue(id) == storedName) { "duplicate offering must not overwrite the name" }
            check(offer(0x3C44AB).count == 1)
            helper.succeed()
        } finally {
            DyeColor.entries.forEach {
                state.removeUnlocked(it)
                state.removeOffered(it)
            }
            previousUnlocked.forEach(state::unlock)
            previousOffered.forEach { (color, ids) -> ids.forEach { state.addOffered(color, it, previousOfferedNames[color]?.get(it)) } }
            config.requiredTypesPerColor = saved
        }
    }

    @GameTest(maxTicks = 100)
    fun altarPlaceCommandAppliesFacing(helper: GameTestHelper) {
        val server = helper.level.server
        val state = ColorProgressState.get(server)
        val previousPos = state.altarPos
        try {
            val source = server.createCommandSourceStack().withLevel(helper.level)
            fun place(relative: BlockPos, facing: String?) {
                val absolute = helper.absolutePos(relative)
                val args = (listOf(absolute.x, absolute.y, absolute.z) + listOfNotNull(facing)).joinToString(" ")
                server.commands.performPrefixedCommand(source, "colorprogress altar place $args")
            }
            place(BlockPos(1, 1, 1), null)
            check(helper.getBlockState(BlockPos(1, 1, 1)).getValue(AltarBlock.FACING) == Direction.NORTH) {
                "Omitting the facing argument must keep the north default"
            }
            place(BlockPos(2, 1, 1), "east")
            check(helper.getBlockState(BlockPos(2, 1, 1)).getValue(AltarBlock.FACING) == Direction.EAST)
            place(BlockPos(3, 1, 1), "up")
            check(!helper.getBlockState(BlockPos(3, 1, 1)).`is`(ModBlocks.ALTAR)) { "A non-horizontal facing must be rejected" }
            helper.succeed()
        } finally {
            state.setAltarPos(previousPos)
        }
    }

    @GameTest(maxTicks = 100)
    fun finalColorOfferingRemovesFoxAndCompletedPlacementIsFoxless(helper: GameTestHelper) {
        val server = helper.level.server
        val state = ColorProgressState.get(server)
        val previousUnlocked = state.unlocked.toSet()
        val previousOffered = state.offered.mapValues { it.value.toList() }
        val previousOfferedNames = state.offeredNames.mapValues { (_, names) -> names.toMap() }
        val previousPos = state.altarPos
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val saved = config.requiredTypesPerColor.copy()
        val boss = BossFightState.get(server)
        val previousBossUnlocked = boss.bossContentUnlocked
        val previousForced = state.grayscaleForced
        try {
            boss.bossContentUnlocked = false
            state.setGrayscaleForced(false)
            DyeColor.entries.forEach {
                state.removeUnlocked(it)
                state.removeOffered(it)
                config.requiredTypesPerColor.set(it, 1)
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
            check(boss.bossContentUnlocked && state.grayscaleForced) { "The final offering opens the boss content and forces grayscale" }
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
            previousOffered.forEach { (color, ids) -> ids.forEach { state.addOffered(color, it, previousOfferedNames[color]?.get(it)) } }
            boss.bossContentUnlocked = previousBossUnlocked
            state.setGrayscaleForced(previousForced)
            state.setAltarPos(previousPos)
            config.requiredTypesPerColor = saved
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
        check(state.offered.getValue(DyeColor.WHITE) == listOf(snowBlockId))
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
    fun altarMinesLikeGravelByHand(helper: GameTestHelper) {
        val position = BlockPos(1, 1, 1)
        helper.setBlock(position, ModBlocks.ALTAR)

        @Suppress("DEPRECATION")
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(GameType.SURVIVAL)
        val absolute = helper.absolutePos(position)
        val state = helper.getBlockState(position)
        val gravel = Blocks.GRAVEL.defaultBlockState()

        val destroySpeed = state.getDestroySpeed(helper.level, absolute)
        check(destroySpeed == gravel.getDestroySpeed(helper.level, absolute)) { "Altar hardness differs from gravel: $destroySpeed" }
        check(ModBlocks.ALTAR.explosionResistance == Blocks.GRAVEL.explosionResistance) {
            "Altar blast resistance differs from gravel: ${ModBlocks.ALTAR.explosionResistance}"
        }
        check(!state.requiresCorrectToolForDrops()) { "A bare hand must be the right tool for the altar" }
        val progress = state.getDestroyProgress(player, helper.level, absolute)
        check(progress > 0.0F) { "Mining progress did not advance on the altar" }
        check(progress == gravel.getDestroyProgress(player, helper.level, absolute)) {
            "Bare-hand mining progress differs from gravel: $progress"
        }
        println("Altar mining evidence: speed=$destroySpeed blast=${ModBlocks.ALTAR.explosionResistance} bareHandProgress=$progress")
        helper.succeed()
    }

    private fun withWhiteRequirement(helper: GameTestHelper, test: (ServerPlayer, AltarBlockEntity, ColorProgressState) -> Unit) {
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val saved = config.requiredTypesPerColor.copy()
        val state = ColorProgressState.get(helper.level.server)
        state.removeUnlocked(DyeColor.WHITE)
        state.removeOffered(DyeColor.WHITE)
        config.requiredTypesPerColor.set(DyeColor.WHITE, 2)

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
            config.requiredTypesPerColor = saved
        }
    }
}
