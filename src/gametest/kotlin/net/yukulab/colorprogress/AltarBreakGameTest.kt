package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.piston.PistonBaseBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.gamerules.GameRules
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.altar.AltarBlockEntity
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState

/**
 * Breaking the altar: what is dropped, what is registered, and what happens to stacks held by open screens. Every
 * check counts real item entities created after a snapshot, never the loot table in isolation. Each test swaps in fresh
 * saved states within one synchronous step and puts the originals back.
 */
class AltarBreakGameTest {
    private fun <T> isolated(server: net.minecraft.server.MinecraftServer, block: (ColorProgressState, BossFightState) -> T): T {
        val storage = server.overworld().dataStorage
        val progress0 = ColorProgressState.get(server)
        val boss0 = BossFightState.get(server)
        val progress = ColorProgressState()
        val boss = BossFightState()
        storage.set(ColorProgressState.TYPE, progress)
        storage.set(BossFightState.TYPE, boss)
        val playersBefore = server.playerList.players.map { it.uuid }.toSet()
        try {
            return block(progress, boss)
        } finally {
            server.playerList.players.toList().filter { it.uuid !in playersBefore }.forEach {
                it.closeContainer()
                server.playerList.remove(it)
            }
            storage.set(ColorProgressState.TYPE, progress0)
            storage.set(BossFightState.TYPE, boss0)
            progress0.setDirty()
            boss0.setDirty()
        }
    }

    private fun player(helper: GameTestHelper, mode: GameType): ServerPlayer {
        @Suppress("DEPRECATION")
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(mode)
        player.inventory.clearContent()
        return player
    }

    private fun itemIds(level: ServerLevel): Set<java.util.UUID> = level.allEntities.filterIsInstance<ItemEntity>().map { it.uuid }.toSet()

    private fun newDrops(level: ServerLevel, before: Set<java.util.UUID>): List<ItemEntity> =
        level.allEntities.filterIsInstance<ItemEntity>().filter { it.uuid !in before }

    private fun dropped(level: ServerLevel, before: Set<java.util.UUID>, item: Item): Int =
        newDrops(level, before).filter { it.item.`is`(item) }.sumOf { it.item.count }

    private fun place(level: ServerLevel, pos: BlockPos): AltarBlockEntity {
        level.setBlock(pos, ModBlocks.ALTAR.defaultBlockState(), Block.UPDATE_ALL)
        return level.getBlockEntity(pos) as AltarBlockEntity
    }

    private fun clear(level: ServerLevel, before: Set<java.util.UUID>) = newDrops(level, before).toList().forEach { it.discard() }

    @GameTest
    fun survivalDropsOneAltarButCreativeDropsNone(helper: GameTestHelper) {
        val level = helper.level
        val pos = helper.absolutePos(BlockPos(1, 2, 1))
        val before = itemIds(level)
        isolated(level.server) { progress, _ ->
            for ((mode, expected) in listOf(GameType.SURVIVAL to 1, GameType.CREATIVE to 0, GameType.SURVIVAL to 1)) {
                val miner = player(helper, mode)
                val mark = itemIds(level)
                place(level, pos)
                progress.setAltarPos(pos)
                check(miner.gameMode.destroyBlock(pos)) { "$mode miner must be able to break the altar" }
                check(level.getBlockState(pos).isAir && level.getBlockEntity(pos) == null) { "The altar must be gone ($mode)" }
                check(progress.altarPos == null) { "Breaking the registered altar clears its registration ($mode)" }
                val count = dropped(level, mark, ModBlocks.ALTAR_ITEM)
                println("Altar break evidence: mode=$mode altarItemsDropped=$count")
                check(count == expected) { "$mode: expected $expected altar item(s), got $count" }
                check(newDrops(level, mark).all { it.item.`is`(ModBlocks.ALTAR_ITEM) }) { "Nothing but the altar may drop ($mode)" }
                clear(level, mark)
            }
            val rules = level.gameRules
            val saved = rules.get(GameRules.BLOCK_DROPS)
            try {
                rules.set(GameRules.BLOCK_DROPS, false, level.server)
                val miner = player(helper, GameType.SURVIVAL)
                val mark = itemIds(level)
                place(level, pos)
                check(miner.gameMode.destroyBlock(pos))
                check(dropped(level, mark, ModBlocks.ALTAR_ITEM) == 0) { "block_drops=false must be respected" }
            } finally {
                rules.set(GameRules.BLOCK_DROPS, saved, level.server)
            }
        }
        clear(level, before)
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
        helper.succeed()
    }

    @GameTest
    fun breakingAnOpenAltarPreservesEveryStackAndKillsStaleScreens(helper: GameTestHelper) {
        val level = helper.level
        val pos = helper.absolutePos(BlockPos(1, 2, 1))
        val before = itemIds(level)
        isolated(level.server) { progress, boss ->
            progress.addOffered(DyeColor.WHITE, Identifier.withDefaultNamespace("snow_block"))
            progress.unlock(DyeColor.RED)
            val history = progress.offered.mapValues { it.value.toList() } to progress.unlocked.toSet()
            val altar = place(level, pos)
            progress.setAltarPos(pos)
            val roomy = player(helper, GameType.SURVIVAL)
            val full = player(helper, GameType.SURVIVAL)
            val breaker = player(helper, GameType.SURVIVAL)
            listOf(roomy, full).forEach { it.setPos(Vec3.atBottomCenterOf(pos.north())) }
            for (slot in 0 until full.inventory.containerSize) full.inventory.setItem(slot, ItemStack(Items.STONE, 64))
            roomy.openMenu(altar)
            full.openMenu(altar)
            val roomyMenu = roomy.containerMenu as AltarMenu
            val fullMenu = full.containerMenu as AltarMenu
            roomyMenu.carried = ItemStack(Items.DIAMOND, 3)
            fullMenu.carried = ItemStack(Items.EMERALD, 5)
            altar.container.setItem(0, ItemStack(Items.APPLE, 13))
            val mark = itemIds(level)

            check(breaker.gameMode.destroyBlock(pos))
            check(roomy.containerMenu === roomy.inventoryMenu && full.containerMenu === full.inventoryMenu) {
                "Every open screen must close"
            }
            check(roomyMenu.carried.isEmpty && fullMenu.carried.isEmpty)
            val diamondsHeld = (0 until roomy.inventory.containerSize).sumOf {
                roomy.inventory.getItem(it).let { s -> if (s.`is`(Items.DIAMOND)) s.count else 0 }
            }
            check(diamondsHeld == 3) { "The roomy viewer gets the cursor back in the inventory: $diamondsHeld" }
            check(dropped(level, mark, Items.DIAMOND) == 0) { "A returned cursor must not also drop" }
            check(dropped(level, mark, Items.EMERALD) == 5) {
                "A full inventory drops the cursor stack once: ${dropped(level, mark, Items.EMERALD)}"
            }
            check(dropped(level, mark, Items.APPLE) == 13) {
                "The unoffered input drops exactly once: ${dropped(level, mark, Items.APPLE)}"
            }
            check(dropped(level, mark, ModBlocks.ALTAR_ITEM) == 1) { "One altar item" }
            check(progress.altarPos == null)
            check(
                progress.offered.mapValues {
                    it.value.toList()
                } to progress.unlocked.toSet() == history,
            ) { "Offering history is untouched" }

            // The old screens act on nothing: not on the leftover stack, not after a new altar takes the same place.
            altar.container.setItem(0, ItemStack(Items.SNOW_BLOCK))
            check(!roomyMenu.clickMenuButton(roomy, 0)) { "A stale OFFER must be refused" }
            check(altar.container.getItem(0).`is`(Items.SNOW_BLOCK) && progress.offered[DyeColor.WHITE]?.size == 1) {
                "Nothing consumed or recorded"
            }
            val replacement = place(level, pos)
            progress.setAltarPos(pos)
            replacement.container.setItem(0, ItemStack(Items.COAL))
            boss.bossContentUnlocked = true
            check(!fullMenu.clickMenuButton(full, 0)) { "A stale OFFER stays refused after a new altar appears at the same spot" }
            check(!fullMenu.clickMenuButton(full, 1)) { "A stale CHASE stays refused too" }
            check(replacement.container.getItem(0).`is`(Items.COAL) && level.getBlockEntity(pos) === replacement)
            check(!ToriiStructure.hasPortal(level, pos) && progress.altarPos == pos && boss.entryPortalPos == null)
            replacement.container.clearContent()
        }
        clear(level, before)
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
        helper.succeed()
    }

    @GameTest
    fun altarExplosionDropsExactlyOneWithoutDecay(helper: GameTestHelper) {
        val level = helper.level
        val pos = helper.absolutePos(BlockPos(1, 2, 1))
        val radius = 3
        val snapshot: Map<BlockPos, BlockState> = BlockPos.betweenClosed(
            pos.offset(-radius, -radius, -radius),
            pos.offset(radius, radius, radius),
        )
            .associate { it.immutable() to level.getBlockState(it) }
        val before = itemIds(level)
        val rules = level.gameRules
        val savedDecay = rules.get(GameRules.BLOCK_EXPLOSION_DROP_DECAY)
        val savedDrops = rules.get(GameRules.BLOCK_DROPS)
        isolated(level.server) { progress, _ ->
            try {
                rules.set(GameRules.BLOCK_EXPLOSION_DROP_DECAY, true, level.server)
                // Decay would give each drop a 1-in-3 chance; ten blasts that all drop one altar rule out chance.
                repeat(10) { round ->
                    val mark = itemIds(level)
                    place(level, pos)
                    progress.setAltarPos(pos)
                    level.explode(null, pos.x + 0.5, pos.y + 0.5, pos.z + 0.5, radius.toFloat(), Level.ExplosionInteraction.BLOCK)
                    check(level.getBlockState(pos).isAir) { "The blast must destroy the altar (round $round)" }
                    check(progress.altarPos == null) { "A destroyed altar is unregistered (round $round)" }
                    val count = dropped(level, mark, ModBlocks.ALTAR_ITEM)
                    check(count == 1) { "Round $round: exactly one altar item, got $count" }
                    clear(level, mark)
                }
                println("Altar explosion evidence: 10/10 blasts with block_explosion_drop_decay=true dropped exactly one altar item")

                rules.set(GameRules.BLOCK_DROPS, false, level.server)
                val mark = itemIds(level)
                place(level, pos)
                level.explode(null, pos.x + 0.5, pos.y + 0.5, pos.z + 0.5, radius.toFloat(), Level.ExplosionInteraction.BLOCK)
                check(level.getBlockState(pos).isAir)
                check(dropped(level, mark, ModBlocks.ALTAR_ITEM) == 0) { "block_drops=false must be respected for blasts too" }
                rules.set(GameRules.BLOCK_DROPS, savedDrops, level.server)

                // A blast that leaves blocks alone leaves the altar, its registration and the drops alone.
                val calm = itemIds(level)
                place(level, pos)
                progress.setAltarPos(pos)
                level.explode(null, pos.x + 0.5, pos.y + 0.5, pos.z + 0.5, radius.toFloat(), Level.ExplosionInteraction.NONE)
                check(level.getBlockState(pos).`is`(ModBlocks.ALTAR) && progress.altarPos == pos)
                check(dropped(level, calm, ModBlocks.ALTAR_ITEM) == 0)
            } finally {
                rules.set(GameRules.BLOCK_EXPLOSION_DROP_DECAY, savedDecay, level.server)
                rules.set(GameRules.BLOCK_DROPS, savedDrops, level.server)
            }
        }
        clear(level, before)
        snapshot.forEach { (p, state) -> level.setBlock(p, state, Block.UPDATE_ALL) }
        clear(level, before)
        helper.succeed()
    }

    @GameTest(maxTicks = 60)
    fun pistonCannotRelocateAltar(helper: GameTestHelper) {
        val level = helper.level
        val pistonPos = BlockPos(1, 1, 1)
        val altarPos = BlockPos(2, 1, 1)
        val before = itemIds(level)
        val altar = helper.absolutePos(altarPos)
        val state = ModBlocks.ALTAR.defaultBlockState()
        Direction.entries.forEach {
            check(!PistonBaseBlock.isPushable(state, level, altar, it, false, it)) { "The altar must not be pushable towards $it" }
            check(!PistonBaseBlock.isPushable(state, level, altar, it, true, it)) {
                "The altar must not be pushable towards $it (destroyable)"
            }
        }
        helper.setBlock(altarPos, ModBlocks.ALTAR)
        val container = helper.getBlockEntity(altarPos, AltarBlockEntity::class.java).container
        container.setItem(0, ItemStack(Items.APPLE, 7))
        helper.setBlock(pistonPos, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST))
        helper.setBlock(BlockPos(1, 2, 1), Blocks.REDSTONE_BLOCK)
        helper.runAfterDelay(15) {
            try {
                check(level.getBlockState(altar).`is`(ModBlocks.ALTAR) && level.getBlockEntity(altar) != null) {
                    "The altar must stay where it is"
                }
                check(!level.getBlockState(helper.absolutePos(pistonPos)).getValue(PistonBaseBlock.EXTENDED)) {
                    "The piston must fail to extend"
                }
                check(dropped(level, before, ModBlocks.ALTAR_ITEM) == 0)
                check(container.getItem(0).count == 7)
            } finally {
                container.clearContent()
                helper.setBlock(BlockPos(1, 2, 1), Blocks.AIR)
                helper.setBlock(pistonPos, Blocks.AIR)
                helper.setBlock(altarPos, Blocks.AIR)
                clear(level, before)
            }
            helper.succeed()
        }
    }

    @GameTest
    fun removalClearsOnlyTheTrackedOverworldAltar(helper: GameTestHelper) = helper.whenBossArenaReady {
        val level = helper.level
        val arena = checkNotNull(level.server.getLevel(ModBossDimension.KEY))
        val tracked = helper.absolutePos(BlockPos(1, 2, 1))
        val other = helper.absolutePos(BlockPos(3, 2, 1))
        val arenaPos = BlockPos(2, 100, 2)
        val before = itemIds(level)
        val arenaBefore = itemIds(arena)
        isolated(level.server) { progress, _ ->
            try {
                place(level, tracked)
                place(level, other)
                progress.setAltarPos(tracked)
                // A plain replacement is no mining: nothing drops, only the matching registration goes.
                level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
                check(progress.altarPos == tracked) { "Removing another, unregistered altar keeps the registration" }
                place(arena, arenaPos)
                progress.setAltarPos(arenaPos)
                arena.setBlock(arenaPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
                check(progress.altarPos == arenaPos) { "The same coordinates in another dimension are not the Overworld altar" }
                progress.setAltarPos(tracked)
                level.setBlock(tracked, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL)
                check(progress.altarPos == null) { "Replacing the registered altar unregisters it" }
                check(dropped(level, before, ModBlocks.ALTAR_ITEM) == 0 && dropped(arena, arenaBefore, ModBlocks.ALTAR_ITEM) == 0) {
                    "Replacing an altar must not produce the altar item"
                }
            } finally {
                level.setBlock(tracked, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
                clear(level, before)
                clear(arena, arenaBefore)
            }
        }
        helper.succeed()
    }
}
