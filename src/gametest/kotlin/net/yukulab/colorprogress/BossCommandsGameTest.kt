package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.commands.CommandSource
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.altar.AltarBlock
import net.yukulab.colorprogress.altar.AltarBlockEntity
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState

class BossCommandsGameTest {
    @GameTest
    fun unlockRejectsIncompleteColors(helper: GameTestHelper) = isolated(helper) { progress, boss ->
        DyeColor.entries.dropLast(1).forEach(progress::unlock)
        command(helper, "unlock", 0, "unlock.incomplete")
        check(!boss.bossContentUnlocked && progress.unlocked.size == 15)
    }

    @GameTest
    fun unlockAcceptsAllColors(helper: GameTestHelper) = isolated(helper) { progress, boss ->
        DyeColor.entries.forEach(progress::unlock)
        command(helper, "unlock", 1, "unlock.success")
        check(boss.bossContentUnlocked)
        command(helper, "unlock", 0, "unlock.already_unlocked")
        check(boss.bossContentUnlocked)
    }

    @GameTest
    fun startRejectsLockedBoss(helper: GameTestHelper) = isolated(helper) { _, boss ->
        command(helper, "start", 0, "start.locked")
        check(!boss.fightActive && boss.summonAliveIds.isEmpty())
    }

    @GameTest
    fun startCreatesPhaseOneSummons(helper: GameTestHelper) = isolated(helper) { _, boss ->
        boss.bossContentUnlocked = true
        command(helper, "start", 1, "start.success")
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        check(boss.fightActive && boss.currentPhase == 1)
        check(boss.summonAliveIds.size == 8)
        check(boss.summonAliveIds.count { arena.getEntity(it)?.type == EntityTypes.ZOMBIE } == 4)
        check(boss.summonAliveIds.count { arena.getEntity(it)?.type == EntityTypes.BOGGED } == 4)
        val summons = boss.summonAliveIds
        command(helper, "start", 0, "start.already_active")
        check(boss.summonAliveIds == summons)
    }

    @GameTest
    fun chaseReplacesRealAltarClosesMenusAndPreservesItems(helper: GameTestHelper) = isolated(helper) { progress, boss ->
        val anchor = helper.absolutePos(BlockPos(3, 2, 1))
        withAltar(helper, anchor) { altar ->
            val level = helper.level
            progress.setAltarPos(anchor)
            boss.entryPortalPos = anchor.above(20)
            val first = helper.makeMockServerPlayerInLevel()
            val second = helper.makeMockServerPlayerInLevel()
            first.setPos(Vec3.atBottomCenterOf(anchor.north()))
            second.setPos(Vec3.atBottomCenterOf(anchor.west()))
            second.deltaMovement = Vec3(0.2, -0.3, 0.1)
            first.openMenu(altar)
            second.openMenu(altar)
            val menu = first.containerMenu as AltarMenu
            val otherMenu = second.containerMenu as AltarMenu
            menu.carried = ItemStack(Items.DIAMOND, 3)
            otherMenu.carried = ItemStack(Items.EMERALD, 5)
            altar.container.setItem(0, ItemStack(Items.APPLE, 13))
            val existingDrop = ItemEntity(level, anchor.x + 0.5, anchor.y + 1.0, anchor.z + 0.5, ItemStack(Items.STICK, 2))
            check(level.addFreshEntity(existingDrop))
            val existingPosition = existingDrop.position()
            val dropsBefore = level.allEntities.filterIsInstance<ItemEntity>().map { it.uuid }.toSet()
            val grayscale = progress.grayscaleForced
            check(menu.stillValid(first) && otherMenu.stillValid(second))
            check(!menu.clickMenuButton(first, 1)) { "Locked boss content must reject Chase" }
            check(level.getBlockEntity(anchor) === altar && altar.container.getItem(0).count == 13)
            check(first.containerMenu === menu && menu.carried.count == 3 && progress.altarPos == anchor)
            check(boss.entryPortalPos == anchor.above(20)) { "Rejected Chase must preserve the existing entry" }
            check(!AltarMenu(99, first.inventory).clickMenuButton(first, 1)) { "A client-only menu cannot replace a server altar" }

            boss.bossContentUnlocked = true
            check(!AltarMenu(99, first.inventory).clickMenuButton(first, 1)) { "A detached menu must fail even after unlocking" }
            val firstPosition = first.position()
            check(menu.clickMenuButton(first, 1)) { "Unlocked Chase must replace the registered altar with the complete torii" }
            check(ToriiStructure.hasPortal(level, anchor) && level.getBlockEntity(anchor) == null)
            check(progress.altarPos == null && boss.entryPortalPos == anchor) { "Existing entry state must migrate to the replaced altar" }
            check(progress.grayscaleForced == grayscale && progress.unlocked.isEmpty()) { "Chase must not alter color progress" }
            check(first.containerMenu === first.inventoryMenu && second.containerMenu === second.inventoryMenu)
            check(menu.carried.isEmpty && otherMenu.carried.isEmpty)
            check(inventoryCount(first, Items.DIAMOND) == 3 && inventoryCount(second, Items.EMERALD) == 5)
            check(first.position() == firstPosition) { "A player already clear of the frame must not move" }
            check(second.position() == Vec3.atBottomCenterOf(anchor.north()) && second.deltaMovement == Vec3.ZERO) {
                "Only the player intersecting the newly placed pillar should move to the front floor"
            }
            check(level.noCollision(second)) { "Relocated player must be clear of the frame" }
            check(existingDrop.position() == existingPosition) { "Existing dropped items must not be relocated" }
            val contents = level.allEntities.filterIsInstance<ItemEntity>().filter { it.uuid !in dropsBefore }
            check(contents.all { it.item.`is`(Items.APPLE) }) { "Normally returned cursors must not also drop" }
            check(contents.sumOf { it.item.count } == 13) { "Altar contents must drop exactly once" }
            assertItemsStayInFront(helper, anchor, contents)
            val placed = ToriiStructure.volumePositions(anchor).associateWith(level::getBlockState)
            check(!menu.stillValid(first) && !menu.clickMenuButton(first, 1)) { "A stale menu must not place a second gate" }
            check(placed.all { (pos, state) -> level.getBlockState(pos) == state })
            check(contents.sumOf { it.item.count } == 13)
        }
    }

    @GameTest
    fun chaseProtectsCursorDropsWhenInventoryIsFull(helper: GameTestHelper) = isolated(helper) { progress, boss ->
        val anchor = helper.absolutePos(BlockPos(3, 2, 1))
        withAltar(helper, anchor) { altar ->
            progress.setAltarPos(anchor)
            boss.bossContentUnlocked = true
            val player = helper.makeMockServerPlayerInLevel()
            player.setPos(Vec3.atBottomCenterOf(anchor))
            for (slot in 0 until player.inventory.containerSize) player.inventory.setItem(slot, ItemStack(Items.STONE, 64))
            player.openMenu(altar)
            val menu = player.containerMenu as AltarMenu
            menu.carried = ItemStack(Items.EMERALD, 7)
            altar.container.setItem(0, ItemStack(Items.APPLE, 11))
            val dropsBefore = helper.level.allEntities.filterIsInstance<ItemEntity>().map { it.uuid }.toSet()
            check(menu.clickMenuButton(player, 1))
            val drops = helper.level.allEntities.filterIsInstance<ItemEntity>().filter {
                it.uuid !in dropsBefore
            }
            check(drops.filter { it.item.`is`(Items.APPLE) }.sumOf { it.item.count } == 11)
            check(drops.filter { it.item.`is`(Items.EMERALD) }.sumOf { it.item.count } == 7)
            check(menu.carried.isEmpty && player.containerMenu === player.inventoryMenu)
            assertItemsStayInFront(helper, anchor, drops)
        }
    }

    @GameTest
    fun chaseRejectsInvalidMenuAndOutOfHeightPlacementWithoutSideEffects(helper: GameTestHelper) = isolated(helper) { progress, boss ->
        val anchor = helper.absolutePos(BlockPos(3, 2, 1)).atY(helper.level.maxY - 3)
        withAltar(helper, anchor) { altar ->
            progress.setAltarPos(anchor)
            boss.entryPortalPos = anchor.below(20)
            boss.bossContentUnlocked = true
            val player = helper.makeMockServerPlayerInLevel()
            player.setPos(Vec3.atBottomCenterOf(anchor.north()))
            player.openMenu(altar)
            val menu = player.containerMenu as AltarMenu
            menu.carried = ItemStack(Items.DIAMOND, 6)
            altar.container.setItem(0, ItemStack(Items.APPLE, 9))
            val before = ToriiStructure.volumePositions(anchor).associateWith(helper.level::getBlockState)
            check(menu.stillValid(player) && !menu.clickMenuButton(player, 1)) { "Volume extending above world height must reject Chase" }
            check(player.containerMenu === menu && menu.carried.count == 6 && altar.container.getItem(0).count == 9)
            check(before.all { (pos, state) -> helper.level.getBlockState(pos) == state })
            check(progress.altarPos == anchor && boss.entryPortalPos == anchor.below(20))
            player.setPos(Vec3.atBottomCenterOf(anchor.north(30)))
            check(!menu.stillValid(player) && !menu.clickMenuButton(player, 1)) { "A distant player must not operate the altar" }
            player.setPos(Vec3.atBottomCenterOf(anchor.north()))
            progress.setAltarPos(anchor.east())
            check(!menu.clickMenuButton(player, 1)) { "The menu must belong to the registered altar" }
            check(player.containerMenu === menu && menu.carried.count == 6 && altar.container.getItem(0).count == 9)
            altar.container.clearContent()
            helper.level.setBlock(anchor, Blocks.AIR.defaultBlockState(), 3)
            helper.level.setBlock(anchor, ModBlocks.ALTAR.defaultBlockState(), 3)
            progress.setAltarPos(anchor)
            check(!menu.stillValid(player) && !menu.clickMenuButton(player, 1)) {
                "A new BE at the same position must not revive a stale menu"
            }
        }
    }

    @GameTest
    fun chasePlacesGateRotatedToTheAltarFacing(helper: GameTestHelper) = isolated(helper) { progress, boss ->
        val anchor = helper.absolutePos(BlockPos(3, 2, 1))
        val front = ToriiStructure.frontOf(anchor, Direction.EAST)
        withAltar(helper, anchor, Direction.EAST) { altar ->
            val level = helper.level
            progress.setAltarPos(anchor)
            boss.bossContentUnlocked = true
            val player = helper.makeMockServerPlayerInLevel()
            // anchor.north() is the low pillar column of an east-facing gate, so the player must move to the front floor.
            player.setPos(Vec3.atBottomCenterOf(anchor.north()))
            for (slot in 0 until player.inventory.containerSize) player.inventory.setItem(slot, ItemStack(Items.STONE, 64))
            player.openMenu(altar)
            val menu = player.containerMenu as AltarMenu
            menu.carried = ItemStack(Items.DIAMOND, 1)
            val dropsBefore = level.allEntities.filterIsInstance<ItemEntity>().map { it.uuid }.toSet()
            check(menu.clickMenuButton(player, 1)) { "Chase must rotate the torii to the altar's east facing" }
            check(level.getBlockEntity(anchor) == null)
            check(ToriiStructure.hasPortal(level, anchor, Direction.EAST) && !ToriiStructure.hasPortal(level, anchor, Direction.NORTH))
            check(boss.entryPortalPos == anchor) {
                "Chase must record the rotated entry portal"
            }
            check(ToriiStructure.portalPositions(anchor, Direction.EAST).all { level.getBlockState(it).`is`(ModBlocks.TORII_PORTAL) })
            check(player.position() == Vec3.atBottomCenterOf(front) && player.deltaMovement == Vec3.ZERO) {
                "A player inside the rotated frame must relocate to the east front floor"
            }
            check(level.noCollision(player))
            val drops = level.allEntities.filterIsInstance<ItemEntity>().filter { it.uuid !in dropsBefore }
            check(drops.filter { it.item.`is`(Items.DIAMOND) }.sumOf { it.item.count } == 1) { "The cursor stack must drop" }
            check(drops.all { it.blockPosition() == front }) {
                "New altar/cursor drops must land in front of the rotated gate"
            }
        }
    }

    private fun inventoryCount(player: ServerPlayer, item: Item): Int = (0 until player.inventory.containerSize).sumOf {
        val stack = player.inventory.getItem(it)
        if (stack.`is`(item)) stack.count else 0
    }

    private fun assertItemsStayInFront(helper: GameTestHelper, anchor: BlockPos, items: List<ItemEntity>) {
        check(items.isNotEmpty())
        val expectedCounts = items.groupBy { it.item.item }.mapValues { (_, drops) -> drops.sumOf { it.item.count } }
        check(items.all { it.blockPosition() == anchor.north() }) { "New altar/cursor drops must start in front of the portal" }
        repeat(8) {
            items.filterNot { it.isRemoved }.forEach {
                it.commonTick()
                it.tick()
            }
            val alive = items.filterNot { it.isRemoved }
            check(alive.all { it.level() === helper.level && helper.level.getEntity(it.uuid) === it }) {
                "Altar/cursor drop teleported into the arena"
            }
            check(alive.all { it.blockPosition() == anchor.north() }) { "Altar/cursor drops must stay on the front floor" }
            val counts = alive.groupBy { it.item.item }.mapValues { (_, drops) -> drops.sumOf { it.item.count } }
            check(counts == expectedCounts) { "Item ticks must preserve every altar/cursor item, including merged stacks" }
        }
    }

    private fun withAltar(
        helper: GameTestHelper,
        anchor: BlockPos,
        facing: Direction = Direction.NORTH,
        action: (AltarBlockEntity) -> Unit,
    ) {
        val level = helper.level
        val positions = ToriiStructure.volumePositions(anchor, facing).filter(level::isInWorldBounds)
        val previous = positions.associateWith(level::getBlockState)
        val playersBefore = level.server.playerList.players.map { it.uuid }.toSet()
        val itemsBefore = level.allEntities.filterIsInstance<ItemEntity>().map { it.uuid }.toSet()
        try {
            positions.forEach { level.setBlock(it, (if (it.y == anchor.y - 1) Blocks.STONE else Blocks.AIR).defaultBlockState(), 3) }
            level.setBlock(anchor, ModBlocks.ALTAR.defaultBlockState().setValue(AltarBlock.FACING, facing), 3)
            action(level.getBlockEntity(anchor) as AltarBlockEntity)
        } finally {
            level.server.playerList.players.toList().filter { it.uuid !in playersBefore }.forEach {
                it.closeContainer()
                level.server.playerList.remove(it)
            }
            (level.getBlockEntity(anchor) as? AltarBlockEntity)?.container?.clearContent()
            previous.forEach { (pos, state) -> level.setBlock(pos, state, 3 or Block.UPDATE_KNOWN_SHAPE) }
            level.allEntities.filterIsInstance<ItemEntity>().filter { it.uuid !in itemsBefore }.toList().forEach { it.discard() }
        }
    }

    private fun command(helper: GameTestHelper, action: String, expected: Int, feedback: String) {
        val messages = mutableListOf<Component>()
        val output = object : CommandSource {
            override fun sendSystemMessage(message: Component) {
                messages += message
            }
            override fun acceptsSuccess() = true
            override fun acceptsFailure() = true
            override fun shouldInformAdmins() = false
        }
        val server = helper.level.server
        val result = server.commands.dispatcher.execute(
            "colorprogress boss $action",
            server.createCommandSourceStack().withSource(output),
        )
        check(result == expected) { "$action returned $result instead of $expected" }
        fun hasFeedback(message: Component): Boolean =
            (message.contents as? TranslatableContents)?.key == "commands.colorprogress.boss.$feedback" ||
                message.siblings.any(::hasFeedback)
        check(messages.any(::hasFeedback)) {
            "Missing $feedback feedback: $messages"
        }
    }

    private fun isolated(helper: GameTestHelper, test: (ColorProgressState, BossFightState) -> Unit) {
        val server = helper.level.server
        val progress = ColorProgressState.get(server)
        val boss = BossFightState.get(server)
        val colors = progress.unlocked.toSet()
        val altar = progress.altarPos
        val entry = boss.entryPortalPos
        val arena = requireNotNull(server.getLevel(ModBossDimension.KEY))
        val entities = arena.allEntities.map { it.uuid }.toSet()
        val unlocked = boss.bossContentUnlocked
        val active = boss.fightActive
        val phase = boss.currentPhase
        val damage = boss.phaseCumulativeDamage
        val tick = boss.phaseStartTick
        val reentry = boss.awaitingReentry
        val summons = boss.summonAliveIds
        try {
            DyeColor.entries.forEach(progress::removeUnlocked)
            boss.bossContentUnlocked = false
            boss.fightActive = false
            boss.summonAliveIds = emptySet()
            test(progress, boss)
            helper.succeed()
        } finally {
            DyeColor.entries.forEach(progress::removeUnlocked)
            colors.forEach(progress::unlock)
            progress.setAltarPos(altar)
            boss.entryPortalPos = entry
            boss.bossContentUnlocked = unlocked
            boss.fightActive = active
            boss.currentPhase = phase
            boss.phaseCumulativeDamage = damage
            boss.phaseStartTick = tick
            boss.awaitingReentry = reentry
            boss.summonAliveIds = summons
            arena.allEntities.toList().filter { it.uuid !in entities }.forEach { it.discard() }
        }
    }
}
