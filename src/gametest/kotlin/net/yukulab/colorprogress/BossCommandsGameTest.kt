package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.commands.CommandSource
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.bossdim.ModBossDimension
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
    fun chaseRespectsGateAndPreservesBlocks(helper: GameTestHelper) = isolated(helper) { progress, boss ->
        val level = helper.level.server.overworld()
        val altar = helper.absolutePos(BlockPos(1, 2, 1))
        val neighbors = listOf(altar.north(), altar.south(), altar.west(), altar.east(), altar.above())
        val positions = neighbors + altar
        val previous = positions.associateWith(level::getBlockState)

        @Suppress("DEPRECATION")
        val player = helper.makeMockServerPlayerInLevel()
        val menu = AltarMenu(7, player.inventory)
        try {
            level.setBlock(altar, ModBlocks.ALTAR.defaultBlockState(), 3)
            neighbors.forEach { level.setBlock(it, Blocks.STONE.defaultBlockState(), 3) }
            level.setBlock(altar.east(), Blocks.AIR.defaultBlockState(), 3)
            progress.setAltarPos(altar)
            check(!menu.clickMenuButton(player, 1))
            check(level.getBlockState(altar.east()).isAir)
            boss.bossContentUnlocked = true
            check(menu.clickMenuButton(player, 1)) { "Unlocked chase must place a portal" }
            check(level.getBlockState(altar.east()).`is`(ModBlocks.TORII_PORTAL))
            check(neighbors.filter { it != altar.east() }.all { level.getBlockState(it).`is`(Blocks.STONE) })
            check(level.getBlockState(altar).`is`(ModBlocks.ALTAR))
            check(!menu.clickMenuButton(player, 1))
            level.setBlock(altar.above(), Blocks.AIR.defaultBlockState(), 3)
            check(menu.clickMenuButton(player, 1))
            check(level.getBlockState(altar.above()).`is`(ModBlocks.TORII_PORTAL))
            progress.setAltarPos(null)
            check(!menu.clickMenuButton(player, 1))
            check(level.getBlockState(altar.east()).`is`(ModBlocks.TORII_PORTAL))
        } finally {
            previous.forEach { (pos, state) -> level.setBlock(pos, state, 3) }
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
