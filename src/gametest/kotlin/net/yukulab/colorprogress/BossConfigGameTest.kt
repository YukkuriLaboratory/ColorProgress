package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.ai.attributes.Attributes
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.portal.ToriiStructure

class BossConfigGameTest {
    private fun encounter(helper: GameTestHelper, action: (GontaroEntity) -> Unit) {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val state = BossFightState.get(arena.server)
        val previous = arena.allEntities.map { it.uuid }.toSet()
        val unlocked = state.bossContentUnlocked
        val defeated = state.defeatedOnce
        val exit = state.exitPortalPos
        val awaitingReentry = state.awaitingReentry
        val phaseStartTick = state.phaseStartTick
        val returnVolume = ToriiStructure.volumePositions(ToriiStructure.RETURN_ANCHOR).associateWith(arena::getBlockState)
        try {
            state.fightActive = false
            state.bossContentUnlocked = true
            BossFightController.start(arena.server)
            val boss = arena.allEntities.filterIsInstance<GontaroEntity>().single()
            state.summonAliveIds.forEach { arena.getEntity(it)?.discard() }
            state.summonAliveIds = emptySet()
            action(boss)
        } finally {
            state.fightActive = false
            state.currentPhase = 1
            state.phaseCumulativeDamage = 0f
            state.summonAliveIds = emptySet()
            state.bossContentUnlocked = unlocked
            state.defeatedOnce = defeated
            state.exitPortalPos = exit
            state.awaitingReentry = awaitingReentry
            state.phaseStartTick = phaseStartTick
            returnVolume.forEach { (pos, block) -> arena.setBlock(pos, block, 3) }
            arena.allEntities.toList().filter { it.uuid !in previous }.forEach { it.discard() }
        }
    }

    @GameTest
    fun configuredMaxHealth(helper: GameTestHelper) = helper.whenBossArenaReady {
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        try {
            config.gontaro.maxHealth = 320
            encounter(helper) { boss ->
                check(boss.health == 320f) { "Configured boss health: expected 320, got ${boss.health}" }
                check(boss.getAttributeValue(Attributes.MAX_HEALTH) == 320.0) {
                    "Configured boss max health: expected 320, got ${boss.getAttributeValue(Attributes.MAX_HEALTH)}"
                }
            }
        } finally {
            config.gontaro.maxHealth = 640
        }
        helper.succeed()
    }

    @GameTest
    fun defaultMaxHealth(helper: GameTestHelper) = helper.whenBossArenaReady {
        encounter(helper) { boss ->
            check(boss.health == 640f) { "Default boss health: expected 640, got ${boss.health}" }
            check(boss.getAttributeValue(Attributes.MAX_HEALTH) == 640.0) {
                "Default boss max health: expected 640, got ${boss.getAttributeValue(Attributes.MAX_HEALTH)}"
            }
        }
        helper.succeed()
    }
}
