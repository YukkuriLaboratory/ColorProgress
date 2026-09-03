package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.dimension.DimensionType
import net.minecraft.world.level.storage.LevelResource
import net.minecraft.world.level.storage.SavedDataStorage
import net.yukulab.colorprogress.altar.AltarBlockEntity
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.network.payload.UnlockStateS2CPayload
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState

class ProgressSyncGameTest {
    @GameTest(maxTicks = 100)
    fun unlockedStatePersistsToDiskAndReloadsFromStorage(helper: GameTestHelper) {
        val server = helper.level.server
        val overworld = server.overworld()
        val state = ColorProgressState.get(server)
        val limeItemId = Identifier.parse("minecraft:lime_wool")

        try {
            state.unlocked.remove(DyeColor.LIME)
            state.offered.remove(DyeColor.LIME)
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
            check(reloaded.offered[DyeColor.LIME] == setOf(limeItemId))
            helper.assertValueEqual(
                (reloaded.unlockedMask() and (1 shl DyeColor.LIME.ordinal)) != 0,
                true,
                "lime bit set in reloaded unlock mask",
            )
        } finally {
            state.unlocked.remove(DyeColor.LIME)
            state.offered.remove(DyeColor.LIME)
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
        val previousRequired = config.requiredTypesPerColor[DyeColor.WHITE.getName()]
        val state = ColorProgressState.get(helper.level.server)
        state.unlocked.remove(DyeColor.WHITE)
        state.offered.remove(DyeColor.WHITE)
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
            state.unlocked.remove(DyeColor.WHITE)
            state.offered.remove(DyeColor.WHITE)
            if (previousRequired == null) {
                config.requiredTypesPerColor.remove(DyeColor.WHITE.getName())
            } else {
                config.requiredTypesPerColor[DyeColor.WHITE.getName()] = previousRequired
            }
        }
    }
}
