package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.commands.CommandSource
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.server.level.ClientInformation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.util.Mth
import net.minecraft.world.entity.AreaEffectCloud
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.projectile.arrow.AbstractArrow
import net.minecraft.world.entity.projectile.arrow.Arrow
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBreathCloud
import net.yukulab.colorprogress.boss.GontaroBreathEntity
import net.yukulab.colorprogress.boss.GontaroBrushEntity
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModEntities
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
                net.minecraft.world.phys.Vec3(0.5, 8.0, 0.5),
            ) < 0.0001,
        ) { "Pre-spawned boss must be at the exact XZ midpoint of the playable floor" }
        val maxHealth = AutoConfig.getConfigHolder(ModConfig::class.java).config.gontaro.maxHealth.coerceAtLeast(1).toFloat()
        check(boss.maxHealth == maxHealth && boss.health == maxHealth)
        check(prespawn(arena) === boss) { "Repeated idle ticks must reuse the same boss" }
        repeat(10) { boss.tick() }
        check(boss.isNoGravity && abs(boss.y - 8.0) <= 0.31) { "Idle boss must hover near its spawn height" }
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

    private fun run(server: net.minecraft.server.MinecraftServer, command: String): Pair<Int, List<Component>> {
        val messages = mutableListOf<Component>()
        val output = object : CommandSource {
            override fun sendSystemMessage(message: Component) {
                messages += message
            }

            override fun acceptsSuccess() = true

            override fun acceptsFailure() = true

            override fun shouldInformAdmins() = false
        }
        val result = server.commands.dispatcher.execute("colorprogress $command", server.createCommandSourceStack().withSource(output))
        return result to messages
    }

    private fun hasFeedback(message: Component, key: String): Boolean =
        (message.contents as? TranslatableContents)?.key == key || message.siblings.any { hasFeedback(it, key) }

    @GameTest
    fun stopRestoresPreStartStateAndHidesBar(helper: GameTestHelper) = helper.whenBossArenaReady {
        encounter(helper) { arena, state ->
            val boss = prespawn(arena)
            val observer = player(arena)
            boss.tick()
            check(observer !in boss.bossEvent!!.players) { "The bar must be hidden before start" }
            BossFightController.start(arena.server)
            boss.tick()
            check(state.fightActive && observer in boss.bossEvent!!.players) { "Start must show the bar" }
            val summons = state.summonAliveIds
            check(summons.isNotEmpty())
            state.currentPhase = 5
            state.phaseCumulativeDamage = 25f
            state.tntWavesSpawned = 1
            state.transitionStage = 2
            state.transitionStartTick = 77L
            state.phaseStartTick = 99L
            boss.setPhase(5)
            boss.setBarrierActive(true)
            boss.health = 100f
            val brush = arena.allEntities.filterIsInstance<GontaroBrushEntity>().single()
            check(brush.hurtServer(arena, boss.damageSources().arrow(Arrow(EntityTypes.ARROW, arena), null), 1f) && brush.isBreathPaused())
            val (result, messages) = run(arena.server, "boss stop")
            check(result == 1 && messages.any { hasFeedback(it, "commands.colorprogress.boss.stop.success") }) { "stop failed: $messages" }
            check(!state.fightActive && !state.awaitingReentry && state.summonAliveIds.isEmpty())
            check(state.currentPhase == 1 && state.phaseCumulativeDamage == 0f && state.tntWavesSpawned == 0)
            check(state.transitionStage == 0 && state.transitionStartTick == 0L && state.phaseStartTick == 0L)
            check(state.bossContentUnlocked && !state.defeatedOnce)
            check(summons.all { arena.getEntity(it) == null || arena.getEntity(it)!!.isRemoved }) { "Summons must be cleared" }
            check(boss.isAlive && arena.allEntities.filterIsInstance<GontaroEntity>().single() === boss)
            check(boss.getSyncedPhase() == BossPhase.BLACK.number && !boss.isBarrierActive() && boss.health == boss.maxHealth)
            check(boss.bossEvent!!.players.isEmpty()) { "Stop must hide the bar immediately" }
            check(!brush.isBreathPaused()) { "Stop must clear the brush interruption" }
            // A surviving player in the arena must not restart the fight.
            repeat(5) {
                BossFightController.tick(arena.server)
                boss.tick()
            }
            check(!state.fightActive && state.summonAliveIds.isEmpty() && boss.bossEvent!!.players.isEmpty())
            // Only an explicit start resumes the fight.
            BossFightController.start(arena.server)
            boss.tick()
            check(state.fightActive && state.currentPhase == 1 && observer in boss.bossEvent!!.players)
        }
    }

    @GameTest
    fun stopWhileAwaitingReentryDoesNotRestartOnReentry(helper: GameTestHelper) = helper.whenBossArenaReady {
        encounter(helper) { arena, state ->
            val boss = prespawn(arena)
            val fighter = player(arena)
            BossFightController.start(arena.server)
            val summon = state.summonAliveIds.firstNotNullOf(arena::getEntity)
            fighter.setGameMode(GameType.SPECTATOR)
            BossFightController.tick(arena.server)
            check(state.fightActive && state.awaitingReentry) { "Everyone leaving must wait for reentry" }
            val breath = GontaroBreathEntity(ModEntities.GONTARO_BREATH, arena)
            breath.phase = BossPhase.GREEN
            breath.setPos(0.5, 4.0, 0.5)
            check(arena.addFreshEntity(breath))
            val cloud = GontaroBreathCloud(ModEntities.GONTARO_BREATH_CLOUD, arena)
            cloud.configure(BossPhase.GREEN)
            cloud.setPos(2.5, 2.0, 2.5)
            check(arena.addFreshEntity(cloud))
            val ownerless = Arrow(EntityTypes.ARROW, arena)
            val bossShot = Arrow(EntityTypes.ARROW, arena).also { it.owner = boss }
            val summonShot = Arrow(EntityTypes.ARROW, arena).also { it.owner = summon }
            val playerShot = Arrow(EntityTypes.ARROW, arena).also { it.owner = fighter }
            val departed = player(arena)
            val offlineShot = Arrow(EntityTypes.ARROW, arena).also { it.owner = departed }
            departed.discard()
            check(offlineShot.owner == null && offlineShot.pickup != AbstractArrow.Pickup.DISALLOWED) {
                "Fixture needs a pick-up-able arrow whose owner no longer resolves"
            }
            val arrows = listOf(ownerless, bossShot, summonShot, playerShot, offlineShot)
            arrows.forEach {
                it.setPos(3.5, 4.0, 3.5)
                check(arena.addFreshEntity(it))
            }
            BossFightController.tick(arena.server)
            check(!breath.isRemoved && !cloud.isRemoved && arrows.none { it.isRemoved }) {
                "Reentry waiting alone must not clear lingering breath or arrows"
            }
            check(run(arena.server, "boss stop").first == 1)
            check(breath.isRemoved && cloud.isRemoved) { "Stop must remove flying breath and lingering clouds" }
            check(listOf(ownerless, bossShot, summonShot).all { it.isRemoved }) { "Stop must remove non-player projectiles" }
            check(!playerShot.isRemoved && !offlineShot.isRemoved) { "Stop must keep pick-up-able player arrows, even offline ones" }
            check(!state.fightActive && !state.awaitingReentry && state.currentPhase == 1)
            fighter.setGameMode(GameType.SURVIVAL)
            repeat(5) {
                BossFightController.tick(arena.server)
                boss.tick()
            }
            check(!state.fightActive && !state.awaitingReentry && state.summonAliveIds.isEmpty())
            check(boss.bossEvent!!.players.isEmpty() && boss.getSyncedPhase() == BossPhase.BLACK.number)
        }
    }

    @GameTest
    fun stopAfterVictoryKeepsBlackPhaseAndPortals(helper: GameTestHelper) = helper.whenBossArenaReady {
        encounter(helper) { arena, state ->
            val entry = BlockPos(1, 2, 3)
            val exit = BlockPos(4, 5, 6)
            state.defeatedOnce = true
            state.entryPortalPos = entry
            state.exitPortalPos = exit
            BossFightController.start(arena.server)
            check(state.fightActive)
            check(run(arena.server, "boss stop").first == 1)
            check(!state.fightActive && !state.awaitingReentry && state.summonAliveIds.isEmpty())
            check(state.currentPhase == BossPhase.BLACK.number) { "The idle broadcast phase must stay BLACK after victory" }
            check(state.defeatedOnce && state.entryPortalPos == entry && state.exitPortalPos == exit)
            check(arena.allEntities.none { (it is GontaroEntity || it is GontaroBrushEntity) && it.isAlive }) {
                "A defeated encounter has no idle boss or brush"
            }
            BossFightController.tick(arena.server)
            check(arena.allEntities.none { it is GontaroEntity && it.isAlive } && !state.fightActive)
        }
    }

    @GameTest
    fun stopOutsideFightFails(helper: GameTestHelper) = encounter(helper) { arena, state ->
        val boss = prespawn(arena)
        val (result, messages) = run(arena.server, "boss stop")
        check(result == 0 && messages.any { hasFeedback(it, "commands.colorprogress.boss.stop.not_active") }) { "Unexpected: $messages" }
        check(!state.fightActive && state.bossContentUnlocked && boss.isAlive)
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
