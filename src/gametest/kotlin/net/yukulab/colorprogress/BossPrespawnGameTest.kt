package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.server.level.ClientInformation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.util.Mth
import net.minecraft.world.entity.AreaEffectCloud
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.projectile.arrow.Arrow
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBreathEntity
import net.yukulab.colorprogress.boss.GontaroBrushEntity
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2

class BossPrespawnGameTest {
    private fun encounter(helper: GameTestHelper, action: (ServerLevel, BossFightState) -> Unit) {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val state = BossFightState.get(arena.server)
        BossFightController.discardTrackedRewards(arena)
        val previous = arena.allEntities.map { it.uuid }.toSet()
        val unlocked = state.bossContentUnlocked
        val active = state.fightActive
        val defeated = state.defeatedOnce
        val phase = state.currentPhase
        val damage = state.phaseCumulativeDamage
        val summons = state.summonAliveIds
        val phaseStart = state.phaseStartTick
        val awaiting = state.awaitingReentry
        val entry = state.entryPortalPos
        val exit = state.exitPortalPos
        try {
            state.bossContentUnlocked = true
            state.fightActive = false
            state.defeatedOnce = false
            state.currentPhase = 1
            state.phaseCumulativeDamage = 0f
            state.summonAliveIds = emptySet()
            state.awaitingReentry = false
            check(arena.allEntities.none { it is GontaroEntity }) { "Arena must initially contain no boss" }
            action(arena, state)
        } finally {
            arena.allEntities.toList().filter { it.uuid !in previous }.forEach { it.discard() }
            state.bossContentUnlocked = unlocked
            state.fightActive = active
            state.defeatedOnce = defeated
            state.currentPhase = phase
            state.phaseCumulativeDamage = damage
            state.summonAliveIds = summons
            state.phaseStartTick = phaseStart
            state.awaitingReentry = awaiting
            state.entryPortalPos = entry
            state.exitPortalPos = exit
        }
        helper.succeed()
    }

    private fun prespawn(arena: ServerLevel): GontaroEntity {
        BossFightController.tick(arena.server)
        val bosses = arena.allEntities.filterIsInstance<GontaroEntity>()
        check(bosses.size == 1) { "Expected exactly one pre-spawned boss before start, found ${bosses.size}" }
        return bosses.single()
    }

    private fun player(arena: ServerLevel): ServerPlayer {
        val player = ServerPlayer(arena.server, arena, GameProfile(UUID.randomUUID(), "observer"), ClientInformation.createDefault())
        val connection = Connection(PacketFlow.SERVERBOUND)
        EmbeddedChannel(connection)
        player.connection = net.minecraft.server.network.ServerGamePacketListenerImpl(
            arena.server,
            connection,
            player,
            CommonListenerCookie.createInitial(player.gameProfile, false),
        )
        player.setGameMode(GameType.SURVIVAL)
        player.setPos(14.0, 2.0, 8.0)
        arena.addNewPlayer(player)
        return player
    }

    @GameTest
    fun prespawnSpawnsIdleBoss(helper: GameTestHelper) = encounter(helper) { arena, state ->
        state.bossContentUnlocked = false
        BossFightController.tick(arena.server)
        check(arena.allEntities.none { it is GontaroEntity }) { "Locked content must not spawn a boss" }
        state.bossContentUnlocked = true
        state.defeatedOnce = true
        BossFightController.tick(arena.server)
        check(arena.allEntities.none { it is GontaroEntity }) { "Defeated boss must not respawn" }
        state.defeatedOnce = false
        val boss = prespawn(arena)
        check(boss.getSyncedPhase() == BossPhase.BLACK.number) { "Conversation boss must use the original black skin" }
        check(
            boss.position().distanceToSqr(
                net.minecraft.world.phys.Vec3(0.5, 7.0, 0.5),
            ) < 0.0001,
        ) { "Pre-spawned boss must be at the exact XZ midpoint of the playable floor" }
        val maxHealth = AutoConfig.getConfigHolder(ModConfig::class.java).config.gontaro.maxHealth.coerceAtLeast(1).toFloat()
        check(boss.maxHealth == maxHealth && boss.health == maxHealth)
        check(prespawn(arena) === boss) { "Repeated idle ticks must reuse the same boss" }
        repeat(10) { boss.tick() }
        check(boss.isNoGravity && abs(boss.y - 7.0) <= 0.31) { "Idle boss must hover near its spawn height" }
    }

    @GameTest
    fun idleSavedBossRecentersWithoutResettingHover(helper: GameTestHelper) = encounter(helper) { arena, _ ->
        val boss = prespawn(arena)
        boss.setPos(8.0, 7.2, 8.0)
        check(prespawn(arena) === boss)
        check(boss.x == 0.5 && boss.z == 0.5 && boss.y == 7.2) {
            "Saved boss must move to the floor center without changing hover height"
        }
    }

    @GameTest
    fun prespawnBossFacesSurvivalPlayer(helper: GameTestHelper) = encounter(helper) { arena, _ ->
        val boss = prespawn(arena)
        val nearest = player(arena)
        player(arena).setPos(-16.0, 2.0, -16.0)
        player(arena).also {
            it.setGameMode(GameType.SPECTATOR)
            it.setPos(8.0, 7.0, 9.0)
        }
        repeat(5) { boss.tick() }
        val yaw = Math.toDegrees(atan2(nearest.z - boss.z, nearest.x - boss.x)).toFloat() - 90f
        check(
            abs(Mth.wrapDegrees(boss.yRot - yaw)) <= 15f,
        ) { "Idle boss must face nearest survival player: expected $yaw, got ${boss.yRot}" }
        check(
            abs(Mth.wrapDegrees(boss.yHeadRot - yaw)) <= 15f,
        ) { "Idle boss head must face nearest survival player" }
    }

    @GameTest
    fun prespawnNoCombatBeforeStart(helper: GameTestHelper) = encounter(helper) { arena, state ->
        // Portal tests can have an unrelated animal in this shared arena already.
        val previous = arena.allEntities.map { it.uuid }.toSet()
        val boss = prespawn(arena)
        val target = player(arena)
        val playerHealth = target.health
        val bossHealth = boss.health
        val interval = AutoConfig.getConfigHolder(ModConfig::class.java).config.gontaro.breathIntervalTicks.coerceAtLeast(1)
        state.phaseStartTick = arena.server.overworld().gameTime - interval
        repeat(20) {
            boss.tick()
            BossFightController.tick(arena.server)
        }
        check(!state.fightActive && state.summonAliveIds.isEmpty()) { "Pre-start ticks must not activate combat or summons" }
        val created = arena.allEntities.filter { it.uuid !in previous }
        check(created.all { it === boss || it === target || it is GontaroBrushEntity }) {
            "Pre-start boss must not create combat entities: ${created.filter {
                it !== boss && it !== target
            }.map { it.type.toString() }}"
        }
        check(
            created.none { it is GontaroBreathEntity || it is AreaEffectCloud },
        ) { "Pre-start boss must not fire breath or clouds" }
        check(target.health == playerHealth) { "Pre-start boss must not damage players" }
        val arrow = Arrow(EntityTypes.ARROW, arena)
        check(!boss.hurtServer(arena, boss.damageSources().arrow(arrow, null), 20f)) { "Pre-start boss must reject projectile damage" }
        check(boss.health == bossHealth && state.phaseCumulativeDamage == 0f)
    }

    @GameTest
    fun startReusesPrespawnedBoss(helper: GameTestHelper) = helper.whenBossArenaReady {
        encounter(helper) { arena, state ->
            val boss = prespawn(arena)
            boss.health = 1f
            boss.setPos(8.0, 7.2, 8.0)
            BossFightController.start(arena.server)
            check(boss.x == 0.5 && boss.z == 0.5 && boss.y == 7.2) {
                "Starting a saved encounter must recenter the boss"
            }
            check(state.fightActive && state.currentPhase == 1 && boss.getSyncedPhase() == 1)
            check(state.summonAliveIds.isNotEmpty()) { "Starting must spawn phase-1 summons" }
            check(state.summonAliveIds.all { arena.getEntity(it)?.isAlive == true })
            val bosses = arena.allEntities.filterIsInstance<GontaroEntity>()
            check(bosses.size == 1 && bosses.single() === boss) { "Starting must reuse the pre-spawned boss without duplication" }
            check(boss.health == boss.maxHealth) { "Starting must restore boss health to full" }
        }
    }
}
