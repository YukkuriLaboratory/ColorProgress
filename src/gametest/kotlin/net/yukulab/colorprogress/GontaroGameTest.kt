package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.util.ProblemReporter
import net.minecraft.world.BossEvent
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.level.GameType
import net.minecraft.world.level.storage.TagValueInput
import net.minecraft.world.level.storage.TagValueOutput
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.registry.ModEntities
import kotlin.math.abs
import kotlin.math.sin

class GontaroGameTest {
    @GameTest
    fun registeredBossHasPersistentFloatingAttributes(helper: GameTestHelper) {
        val id = Identifier.fromNamespaceAndPath("colorprogress", "gontaro")
        check(BuiltInRegistries.ENTITY_TYPE.containsKey(id)) { "Gontaro entity must be registered" }
        val boss = helper.spawn(BuiltInRegistries.ENTITY_TYPE.getValue(id), BlockPos(1, 3, 1)) as Mob
        check(boss.health == 640f && boss.maxHealth == 640f)
        check(boss.isNoGravity)
        check(boss.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == 1.0)
        check(boss.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0.0)
        check(boss.isPersistenceRequired && !boss.removeWhenFarAway(1.0e9))
        helper.succeed()
    }

    @GameTest
    fun phaseHealthAndPositionSurviveSaveLoad(helper: GameTestHelper) {
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 3, 1))
        check(boss.getSyncedPhase() == 1)
        boss.setPhase(5)
        check(boss.getSyncedPhase() == 5)
        val redTexture = Identifier.parse("colorprogress:textures/entity/boss/gontaro_phase_red.png")
        check(GontaroEntity.textureForPhase(boss.getSyncedPhase()) == redTexture)
        check(boss.bossEvent!!.color == BossEvent.BossBarColor.RED)
        boss.health = 517f
        val output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.level.registryAccess())
        boss.saveWithoutId(output)
        val reloaded = GontaroEntity(ModEntities.GONTARO, helper.level)
        reloaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.level.registryAccess(), output.buildResult()))
        check(reloaded.getSyncedPhase() == 5)
        check(reloaded.bossEvent!!.id == reloaded.uuid) { "Reloaded boss bar must identify its entity" }
        check(reloaded.bossEvent!!.id == boss.bossEvent!!.id)
        check(reloaded.health == 517f && reloaded.maxHealth == 640f)
        check(reloaded.position() == boss.position())
        check(reloaded.isNoGravity && reloaded.isPersistenceRequired)
        helper.succeed()
    }

    @GameTest
    fun tracksNearestSurvivalAndIgnoresOtherModes(helper: GameTestHelper) {
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 3, 1))
        val survival = helper.makeMockPlayer(GameType.SURVIVAL)
        val farther = helper.makeMockPlayer(GameType.SURVIVAL)
        val spectator = helper.makeMockPlayer(GameType.SPECTATOR)
        val creative = helper.makeMockPlayer(GameType.CREATIVE)
        val adventure = helper.makeMockPlayer(GameType.ADVENTURE)
        survival.setPos(boss.x + 4, boss.y, boss.z)
        farther.setPos(boss.x - 8, boss.y, boss.z)
        listOf(spectator, creative, adventure).forEach { it.setPos(boss.x, boss.y, boss.z + 1) }
        val players = listOf(farther, spectator, creative, adventure, survival)
        boss.faceNearestSurvivalPlayer(players)
        check(abs(boss.yRot + 90f) < 0.01f)
        check(boss.yBodyRot == boss.yRot && boss.yHeadRot == boss.yRot)
        survival.setPos(boss.x, boss.y, boss.z + 3)
        boss.faceNearestSurvivalPlayer(players)
        check(abs(boss.yRot) < 0.01f)
        helper.succeed()
    }

    @GameTest(maxTicks = 150)
    fun hoverDoesNotDriftAndDamageUsesVanillaPath(helper: GameTestHelper) {
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 30, 1))
        val startY = boss.y
        check(!boss.addEffect(MobEffectInstance(MobEffects.POISON, 200)))
        check(!boss.causeFallDamage(100.0, 1f, boss.damageSources().fall()))
        check(boss.hurtServer(helper.level, boss.damageSources().generic(), 10f))
        check(boss.health == 630f)
        helper.runAfterDelay(126) {
            val expectedY = startY + sin(boss.tickCount / 20.0) * 0.3
            check(abs(boss.y - expectedY) < 0.0001) {
                "Hover drift: actual=${boss.y}, expected=$expectedY, tick=${boss.tickCount}, alive=${boss.isAlive}, removed=${boss.isRemoved}"
            }
            check(abs(boss.bossEvent!!.progress - 630f / 640f) < 0.0001) {
                "Unexpected health/bar: health=${boss.health}, progress=${boss.bossEvent!!.progress}"
            }
            helper.succeed()
        }
    }

    @GameTest
    fun bossBarTracksRangeAndCleansUpOnDeath(helper: GameTestHelper) {
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 3, 1))
        val state = BossFightState.get(helper.level.server)
        val wasActive = state.fightActive

        @Suppress("DEPRECATION")
        val player = helper.makeMockServerPlayerInLevel()
        try {
            player.setPos(boss.x + 10, boss.y, boss.z)
            state.fightActive = false
            boss.tick()
            check(player !in boss.bossEvent!!.players) { "The bar must stay hidden outside an active fight" }
            state.fightActive = true
            boss.tick()
            check(player in boss.bossEvent!!.players)
            player.setPos(boss.x + 129, boss.y, boss.z)
            boss.tick()
            check(player !in boss.bossEvent!!.players)
            player.setPos(boss.x + 10, boss.y, boss.z)
            boss.tick()
            check(player in boss.bossEvent!!.players)
            state.fightActive = false
            boss.tick()
            check(player !in boss.bossEvent!!.players) { "Leaving the active fight must unsubscribe everyone" }
            state.fightActive = true
            boss.tick()
            check(player in boss.bossEvent!!.players)
            boss.hurtServer(helper.level, boss.damageSources().genericKill(), 1000f)
            check(!boss.isAlive && boss.bossEvent!!.players.isEmpty())
        } finally {
            state.fightActive = wasActive
        }
        helper.succeed()
    }
}
