package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.ExperienceOrb
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.gamerules.GameRules
import net.yukulab.colorprogress.bossdim.ModBossDimension

class BossKeepInventoryGameTest {
    @GameTest
    fun arenaKeepsInventoryAndExperience(helper: GameTestHelper) {
        verifyDeath(helper, requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY)), true)
    }

    @GameTest
    fun overworldDropsInventoryAndExperience(helper: GameTestHelper) {
        verifyDeath(helper, helper.level.server.overworld(), false)
    }

    private fun verifyDeath(helper: GameTestHelper, level: ServerLevel, keep: Boolean) {
        helper.assertFalse(level.gameRules.get(GameRules.KEEP_INVENTORY), "test requires vanilla keepInventory=false")
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(GameType.SURVIVAL)
        val pos = if (keep) BlockPos(8, 4, 8) else helper.absolutePos(BlockPos(1, 2, 1))
        level.getChunkAt(pos)
        player.teleportTo(level, pos.x + 0.5, pos.y.toDouble(), pos.z + 0.5, emptySet(), 0f, 0f, true)
        player.inventory.clearContent()
        player.inventory.setItem(0, ItemStack(Items.DIAMOND, 7))
        player.inventory.setItem(9, ItemStack(Items.IRON_INGOT, 13))
        player.giveExperiencePoints(100)
        val xpLevel = player.experienceLevel
        val xpProgress = player.experienceProgress
        val bounds = player.boundingBox.inflate(5.0)
        helper.assertTrue(level.getEntitiesOfClass(ItemEntity::class.java, bounds).isEmpty(), "no preexisting items")
        helper.assertTrue(level.getEntitiesOfClass(ExperienceOrb::class.java, bounds).isEmpty(), "no preexisting XP")
        var currentPlayer = player
        try {
            // Mock clients never acknowledge loading, so damage is immune; invoke the real death path.
            player.health = 0f
            player.die(player.damageSources().genericKill())
            helper.assertTrue(player.isDeadOrDying, "player must actually die")
            helper.assertValueEqual(player.inventory.getItem(0).count, if (keep) 7 else 0, "death inventory diamond count")
            val drops = level.getEntitiesOfClass(ItemEntity::class.java, bounds)
            helper.assertValueEqual(
                drops.sumOf { if (it.item.`is`(Items.DIAMOND)) it.item.count else 0 },
                if (keep) 0 else 7,
                "diamond drops",
            )
            helper.assertValueEqual(
                drops.sumOf { if (it.item.`is`(Items.IRON_INGOT)) it.item.count else 0 },
                if (keep) 0 else 13,
                "iron drops",
            )
            if (keep) helper.assertTrue(drops.isEmpty(), "arena must not spawn any item drops")
            val orbs = level.getEntitiesOfClass(ExperienceOrb::class.java, bounds)
            helper.assertValueEqual(orbs.isEmpty(), keep, "XP drops are dimension scoped")
            currentPlayer = level.server.playerList.respawn(player, false, Entity.RemovalReason.KILLED)
            helper.assertValueEqual(currentPlayer.level().dimension(), Level.OVERWORLD, "vanilla world-spawn respawn")
            helper.assertValueEqual(currentPlayer.inventory.getItem(0).count, if (keep) 7 else 0, "respawn diamond count")
            helper.assertValueEqual(currentPlayer.inventory.getItem(9).count, if (keep) 13 else 0, "respawn iron count")
            if (keep) {
                helper.assertTrue(currentPlayer.inventory.getItem(0).`is`(Items.DIAMOND), "diamond identity retained")
                helper.assertTrue(currentPlayer.inventory.getItem(9).`is`(Items.IRON_INGOT), "iron identity retained")
            }
            helper.assertValueEqual(currentPlayer.totalExperience, if (keep) 100 else 0, "respawn total XP")
            helper.assertValueEqual(currentPlayer.experienceLevel, if (keep) xpLevel else 0, "respawn XP level")
            helper.assertValueEqual(currentPlayer.experienceProgress, if (keep) xpProgress else 0f, "respawn XP progress")
        } finally {
            level.getEntitiesOfClass(ItemEntity::class.java, bounds).forEach { it.discard() }
            level.getEntitiesOfClass(ExperienceOrb::class.java, bounds).forEach { it.discard() }
            level.server.playerList.remove(currentPlayer)
        }
        helper.succeed()
    }
}
