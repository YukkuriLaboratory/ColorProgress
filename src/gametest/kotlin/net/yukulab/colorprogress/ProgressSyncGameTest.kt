package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.permissions.LevelBasedPermissionSet
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.dimension.DimensionType
import net.minecraft.world.level.storage.LevelResource
import net.minecraft.world.level.storage.SavedDataStorage
import net.yukulab.colorprogress.altar.AltarBlock
import net.yukulab.colorprogress.altar.AltarBlockEntity
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.network.payload.UnlockStateS2CPayload
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState

class ProgressSyncGameTest {
    @GameTest
    fun grayscaleCommandTogglesForcedState(helper: GameTestHelper) {
        val state = ColorProgressState.get(helper.level.server)
        val previous = state.grayscaleForced
        try {
            state.setGrayscaleForced(false)
            grayscaleCommand(helper, "on")
            check(state.grayscaleForced) { "grayscale on must enable the persistent forced flag" }
            grayscaleCommand(helper, "off")
            check(!state.grayscaleForced) { "grayscale off must disable the persistent forced flag" }
        } finally {
            state.setGrayscaleForced(previous)
        }
        helper.succeed()
    }

    @GameTest(maxTicks = 100)
    fun grayscaleCommandPersistsToDiskAndReloads(helper: GameTestHelper) {
        val server = helper.level.server
        val overworld = server.overworld()
        val state = ColorProgressState.get(server)
        val previous = state.grayscaleForced
        try {
            state.setGrayscaleForced(false)
            overworld.dataStorage.saveAndJoin()
            grayscaleCommand(helper, "on")
            overworld.dataStorage.saveAndJoin()
            check(!state.isDirty) { "save must clear the dirty flag" }
            val reloaded = SavedDataStorage(
                DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT)).resolve("data"),
                server.fixerUpper,
                overworld.registryAccess(),
            ).computeIfAbsent(ColorProgressState.TYPE)
            check(reloaded.grayscaleForced) { "grayscale on must survive a fresh SavedDataStorage reload" }
        } finally {
            state.setGrayscaleForced(previous)
            overworld.dataStorage.saveAndJoin()
        }
        helper.succeed()
    }

    @GameTest(maxTicks = 100)
    fun lastAltarOfferingForcesGrayscaleAndRemovesFox(helper: GameTestHelper) {
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val requirements = config.requiredTypesPerColor.copy()
        val state = ColorProgressState.get(helper.level.server)
        val unlocked = state.unlocked.toSet()
        val offered = state.offered
        val offeredNames = state.offeredNames.mapValues { (_, names) -> names.toMap() }
        val forced = state.grayscaleForced
        val altarPos = state.altarPos
        val boss = BossFightState.get(helper.level.server)
        val bossUnlocked = boss.bossContentUnlocked
        try {
            boss.bossContentUnlocked = false
            DyeColor.entries.forEach { color ->
                state.removeUnlocked(color)
                state.removeOffered(color)
                config.requiredTypesPerColor.set(color, 1)
            }
            state.setGrayscaleForced(false)
            val position = BlockPos(1, 1, 1)
            helper.setBlock(position, ModBlocks.ALTAR)
            state.setAltarPos(helper.absolutePos(position))
            val altar = helper.getBlockEntity(position, AltarBlockEntity::class.java)

            @Suppress("DEPRECATION")
            val player = helper.makeMockServerPlayerInLevel()
            val menu = AltarMenu(1, player.inventory, altar)
            DyeColor.entries.forEachIndexed { index, color ->
                check(!state.grayscaleForced) { "grayscale must not be forced before the final offering" }
                check(helper.getBlockState(position).getValue(AltarBlock.FOX))
                val wool = BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:${color.getName()}_wool"))
                altar.container.setItem(0, ItemStack(wool))
                check(menu.clickMenuButton(player, 0))
                check(altar.container.getItem(0).isEmpty)
                check(color in state.unlocked) { "$color wool must unlock its color" }
                check(state.unlocked.size == index + 1)
            }
            check(state.allColorsUnlocked())
            check(!helper.getBlockState(position).getValue(AltarBlock.FOX)) { "final unlock must remove the altar fox" }
            check(state.grayscaleForced) { "final altar unlock must force grayscale" }
            check(boss.bossContentUnlocked) { "final altar unlock must open the boss content" }
            check(state.unlockedMask() == (1 shl DyeColor.entries.size) - 1) {
                "the true unlock mask stays complete while grayscale is forced"
            }
        } finally {
            DyeColor.entries.forEach { color ->
                state.removeUnlocked(color)
                state.removeOffered(color)
            }
            unlocked.forEach(state::unlock)
            offered.forEach { (color, items) -> items.forEach { state.addOffered(color, it, offeredNames[color]?.get(it)) } }
            state.setGrayscaleForced(forced)
            state.setAltarPos(altarPos)
            config.requiredTypesPerColor = requirements
            boss.bossContentUnlocked = bossUnlocked
        }
        helper.succeed()
    }

    private fun grayscaleCommand(helper: GameTestHelper, action: String) {
        val server = helper.level.server
        val source = server.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER)
        server.commands.performPrefixedCommand(source, "colorprogress grayscale $action")
    }

    @GameTest(maxTicks = 100)
    fun unlockedStatePersistsToDiskAndReloadsFromStorage(helper: GameTestHelper) {
        val server = helper.level.server
        val overworld = server.overworld()
        val state = ColorProgressState.get(server)
        val limeItemId = Identifier.parse("minecraft:lime_wool")

        try {
            state.removeUnlocked(DyeColor.LIME)
            state.removeOffered(DyeColor.LIME)
            overworld.dataStorage.saveAndJoin()
            check(!state.isDirty) { "baseline save must clear the dirty flag" }

            check(state.unlock(DyeColor.LIME))
            check(state.addOffered(DyeColor.LIME, limeItemId))
            check(state.isDirty) { "unlock must mark the saved data dirty" }

            overworld.dataStorage.saveAndJoin()
            check(!state.isDirty) { "save must clear the dirty flag" }

            // Fresh storage = cache miss, forcing the full gzip read + datafix + codec parse from disk.
            val reloaded = SavedDataStorage(
                DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT)).resolve("data"),
                server.fixerUpper,
                overworld.registryAccess(),
            ).computeIfAbsent(ColorProgressState.TYPE)

            check(DyeColor.LIME in reloaded.unlocked)
            check(reloaded.offered[DyeColor.LIME] == listOf(limeItemId))
            helper.assertValueEqual(
                (reloaded.unlockedMask() and (1 shl DyeColor.LIME.ordinal)) != 0,
                true,
                "lime bit set in reloaded unlock mask",
            )
        } finally {
            state.removeUnlocked(DyeColor.LIME)
            state.removeOffered(DyeColor.LIME)
        }
        helper.succeed()
    }

    @GameTest
    fun broadcastSendsUnlockStateToConnectedPlayer(helper: GameTestHelper) {
        @Suppress("DEPRECATION")
        val player = helper.makeMockServerPlayerInLevel()
        assertUnlockStateRegistered()

        UnlockSync.broadcast(helper.level.server, 0xFFFF, List(DyeColor.entries.size) { it })
        UnlockSync.send(player, 1, List(DyeColor.entries.size) { 0 })

        helper.assertTrue(player.connection.isAcceptingMessages, "player must still be connected after sync")
        helper.succeed()
    }

    @GameTest
    fun joinEventDeliversUnlockStateToLateJoiner(helper: GameTestHelper) {
        // placeNewPlayer (run by makeMockServerPlayerInLevel) already fires JOIN, invoking the UnlockSync listener.
        @Suppress("DEPRECATION")
        val player = helper.makeMockServerPlayerInLevel()
        assertUnlockStateRegistered()

        // Directly re-invoke the registered JOIN invoker to prove the late-join path sends without throwing.
        ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(
            player.connection,
            ServerPlayNetworking.getSender(player),
            helper.level.server,
        )

        helper.assertTrue(player.connection.isAcceptingMessages, "player must still be connected after JOIN sync")
        helper.succeed()
    }

    // Mock players skip the configuration handshake, so canSend is always false for them;
    // a duplicate register throwing IllegalArgumentException proves mod-init registration instead.
    private fun assertUnlockStateRegistered() {
        try {
            PayloadTypeRegistry.clientboundPlay().register(UnlockStateS2CPayload.TYPE, UnlockStateS2CPayload.CODEC)
        } catch (expected: IllegalArgumentException) {
            return
        }
        throw AssertionError("unlock_state payload must already be registered clientbound during mod init")
    }

    @GameTest(maxTicks = 100)
    fun fullOfferLoopUnlocksWhiteAndBroadcasts(helper: GameTestHelper) = withWhiteRequirement(helper) { player, altar, state ->
        altar.container.setItem(0, ItemStack(Items.SNOW_BLOCK))
        check(AltarMenu(1, player.inventory, altar).clickMenuButton(player, 0))
        check(altar.container.getItem(0).isEmpty)
        check(DyeColor.WHITE !in state.unlocked)

        altar.container.setItem(0, ItemStack(Items.QUARTZ_BLOCK))
        check(AltarMenu(2, player.inventory, altar).clickMenuButton(player, 0))
        check(altar.container.getItem(0).isEmpty)

        check(DyeColor.WHITE in state.unlocked)
        helper.assertValueEqual(
            (state.unlockedMask() and (1 shl DyeColor.WHITE.ordinal)) != 0,
            true,
            "white bit set in unlock mask",
        )
        helper.assertValueEqual(state.counts()[DyeColor.WHITE.ordinal], 2, "white offered count")
        check(state.isDirty)
        helper.assertTrue(player.connection.isAcceptingMessages, "player must still be connected after broadcast")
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
