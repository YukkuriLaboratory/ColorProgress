package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket
import net.minecraft.server.level.ClientInformation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.item.PrimedTnt
import net.minecraft.world.entity.projectile.arrow.Arrow
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.BossTntWaves
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.state.ColorProgressState
import java.util.UUID

class DevelopmentBossCommandsGameTest {
    private val createdPlayers = mutableListOf<ServerPlayer>()
    private val channels = mutableListOf<EmbeddedChannel>()

    @GameTest
    fun middlePhaseUnlocksColorsAndKeepsFightingAfterTick(helper: GameTestHelper) =
        encounter(helper, BossPhase.LIGHT_BLUE) { arena, state, player ->
            check(state.summonAliveIds.count { arena.getEntity(it)?.type == EntityTypes.VEX } == 12)
            check(state.summonAliveIds.count { arena.getEntity(it)?.type == EntityTypes.STRAY } == 4)
            val summons = state.summonAliveIds
            val position = player.position()
            player.setGameMode(GameType.CREATIVE)
            check(command(player, "dev boss start 16") == 0)
            check(player.gameMode() == GameType.CREATIVE && player.position() == position)
            check(state.currentPhase == BossPhase.LIGHT_BLUE.number && state.summonAliveIds == summons)
        }

    @GameTest
    fun devStartShowsBossBarAndStopHidesIt(helper: GameTestHelper) = encounter(helper, BossPhase.LIGHT_BLUE) { arena, state, player ->
        val boss = arena.allEntities.filterIsInstance<GontaroEntity>().single()
        boss.tick()
        check(player in boss.bossEvent!!.players) { "A dev start must show the boss bar to arena players" }
        check(command(player, "boss stop") == 1)
        check(!state.fightActive && boss.bossEvent!!.players.isEmpty())
        boss.tick()
        check(boss.bossEvent!!.players.isEmpty() && boss.getSyncedPhase() == BossPhase.BLACK.number)
    }

    @GameTest
    fun redPhaseBeginsWithFirstTntWave(helper: GameTestHelper) = encounter(helper, BossPhase.RED) { arena, state, _ ->
        check(state.tntWavesSpawned == 1)
        check(state.summonAliveIds.size == BossTntWaves.positions(0).size)
        check(state.summonAliveIds.all { arena.getEntity(it) is PrimedTnt })
    }

    @GameTest
    fun finalPhaseStartsWithFinalSummonsAndFullHealth(helper: GameTestHelper) = encounter(helper, BossPhase.BLACK) { arena, state, _ ->
        for (type in listOf(EntityTypes.WITHER_SKELETON, EntityTypes.PIGLIN_BRUTE, EntityTypes.VINDICATOR)) {
            check(state.summonAliveIds.count { arena.getEntity(it)?.type == type } == 4)
        }
        check(arena.allEntities.filterIsInstance<GontaroEntity>().single().health == 640f)
    }

    @GameTest
    fun configuredHealthAllowsFinalPhaseToComplete(helper: GameTestHelper) = isolated(helper) { arena, state, player ->
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val maxHealth = config.gontaro.maxHealth
        try {
            config.gontaro.maxHealth = 320
            state.defeatedOnce = true
            check(command(player, "dev boss start 16") == 1)
            val boss = arena.allEntities.filterIsInstance<GontaroEntity>().single()
            check(boss.health == 320f && boss.maxHealth == 320f)
            state.summonAliveIds.forEach { arena.getEntity(it)?.discard() }
            BossFightController.tick(arena.server)
            check(state.summonAliveIds.isEmpty() && !boss.isBarrierActive())
            val arrow = Arrow(EntityTypes.ARROW, arena)
            val damage = boss.damageSources().arrow(arrow, player)
            check(boss.hurtServer(arena, damage, 20f))
            check(boss.isAlive && state.fightActive && state.phaseCumulativeDamage == 20f)
            check(boss.hurtServer(arena, damage, 20f))
            check(!state.fightActive && state.phaseCumulativeDamage == 40f && boss.isRemoved)
        } finally {
            config.gontaro.maxHealth = maxHealth
        }
    }

    @GameTest
    fun normalStartStillRequiresUnlockAndBeginsAtPhaseOne(helper: GameTestHelper) = isolated(helper) { arena, state, player ->
        check(command(player, "boss start") == 0)
        check(!state.fightActive && !state.bossContentUnlocked)
        state.bossContentUnlocked = true
        check(command(player, "boss start") == 1)
        check(state.currentPhase == 1)
        check(arena.allEntities.filterIsInstance<GontaroEntity>().single().health == 640f)
    }

    @GameTest
    fun deathAndRespawnAllowRepeatedPhaseSelection(helper: GameTestHelper) = isolated(helper) { arena, state, player ->
        check(command(player, "dev boss start 12") == 1)
        var fighter = player
        for (phase in listOf(BossPhase.RED, BossPhase.BLACK)) {
            val oldSummons = state.summonAliveIds.mapNotNull(arena::getEntity)
            check(oldSummons.isNotEmpty())
            fighter.health = 0f
            fighter.die(fighter.damageSources().genericKill())
            check(!fighter.isAlive)
            BossFightController.tick(arena.server)
            check(state.fightActive && state.awaitingReentry && state.currentPhase == 1)
            check(state.summonAliveIds.isEmpty() && oldSummons.all { it.isRemoved })
            fighter = respawn(fighter)
            check(fighter.isAlive && fighter.level().dimension() == Level.OVERWORLD)
            check(command(fighter, "boss start") == 0)
            BossFightController.start(arena.server, phase)
            check(state.awaitingReentry && state.currentPhase == 1) { "Normal starts must still reject an active encounter" }
            check(command(fighter, "dev boss start ${phase.number}") == 1)
            check(fighter.level() === arena && fighter.gameMode() == GameType.SURVIVAL)
            check(fighter.position() == Vec3.atBottomCenterOf(ToriiStructure.RETURN_ANCHOR.north()))
            check(state.fightActive && !state.awaitingReentry && state.currentPhase == phase.number)
            check(state.phaseCumulativeDamage == 0f && state.transitionStage == 0 && state.transitionStartTick == 0L)
            val boss = arena.allEntities.filterIsInstance<GontaroEntity>().single()
            check(boss.health == 640f && boss.getSyncedPhase() == phase.number && boss.isBarrierActive())
            if (phase == BossPhase.RED) {
                check(state.tntWavesSpawned == 1 && state.summonAliveIds.size == BossTntWaves.positions(0).size)
                check(state.summonAliveIds.all { arena.getEntity(it) is PrimedTnt })
            } else {
                check(state.tntWavesSpawned == 0)
                for (type in listOf(EntityTypes.WITHER_SKELETON, EntityTypes.PIGLIN_BRUTE, EntityTypes.VINDICATOR)) {
                    check(state.summonAliveIds.count { arena.getEntity(it)?.type == type } == 4)
                }
            }
            BossFightController.tick(arena.server)
            check(state.currentPhase == phase.number && !state.awaitingReentry)
        }
    }

    @GameTest
    fun respawnCannotRestartWhileAnotherPlayerIsFighting(helper: GameTestHelper) = isolated(helper) { arena, state, player ->
        check(command(player, "dev boss start 12") == 1)
        val survivor = this.player(arena)
        survivor.setGameMode(GameType.SURVIVAL)
        player.health = 0f
        player.die(player.damageSources().genericKill())
        check(!player.isAlive)
        BossFightController.tick(arena.server)
        check(state.fightActive && !state.awaitingReentry && state.currentPhase == BossPhase.LIGHT_BLUE.number)
        val summons = state.summonAliveIds
        val respawned = respawn(player)
        val position = respawned.position()
        val mode = respawned.gameMode()
        check(respawned.isAlive && respawned.level().dimension() == Level.OVERWORLD)
        check(command(respawned, "dev boss start 5") == 0)
        check(respawned.level().dimension() == Level.OVERWORLD && respawned.position() == position && respawned.gameMode() == mode)
        check(state.currentPhase == BossPhase.LIGHT_BLUE.number && state.summonAliveIds == summons && !state.awaitingReentry)
    }

    private fun encounter(helper: GameTestHelper, phase: BossPhase, action: (ServerLevel, BossFightState, ServerPlayer) -> Unit) =
        isolated(helper) { arena, state, player ->
            state.awaitingReentry = true
            state.phaseCumulativeDamage = 19f
            state.transitionStage = 3
            state.transitionStartTick = 123L
            state.tntWavesSpawned = BossTntWaves.WAVE_COUNT
            check(command(player, "dev boss start ${phase.number}") == 1)
            check(player.level() === arena && player.gameMode() == GameType.SURVIVAL)
            check(player.position() == Vec3.atBottomCenterOf(ToriiStructure.RETURN_ANCHOR.north()))
            check(player.deltaMovement == Vec3.ZERO && player.fallDistance == 0.0)
            check(ColorProgressState.get(arena.server).allColorsUnlocked() && state.bossContentUnlocked)
            check(state.fightActive && state.currentPhase == phase.number && !state.awaitingReentry)
            check(state.phaseCumulativeDamage == 0f && state.transitionStage == 0 && state.transitionStartTick == 0L)
            val boss = arena.allEntities.filterIsInstance<GontaroEntity>().single()
            check(boss.getSyncedPhase() == phase.number && boss.isBarrierActive())
            check(boss.health == 640f)
            check(state.tntWavesSpawned == if (phase == BossPhase.RED) 1 else 0)
            BossFightController.tick(arena.server)
            check(state.currentPhase == phase.number && !state.awaitingReentry) {
                "The requested phase must survive the next controller tick"
            }
            action(arena, state, player)
        }

    private fun command(player: ServerPlayer, action: String): Int = player.level().server.commands.dispatcher.execute(
        "colorprogress $action",
        player.level().server.createCommandSourceStack().withEntity(player).withLevel(player.level()),
    )

    private fun player(level: ServerLevel): ServerPlayer {
        val player = ServerPlayer(level.server, level, GameProfile(UUID.randomUUID(), "dev-fighter"), ClientInformation.createDefault())
        val connection = Connection(PacketFlow.SERVERBOUND)
        channels += EmbeddedChannel(connection)
        player.connection = net.minecraft.server.network.ServerGamePacketListenerImpl(
            level.server,
            connection,
            player,
            CommonListenerCookie.createInitial(player.gameProfile, false),
        )
        player.setGameMode(GameType.CREATIVE)
        player.setPos(7.0, 3.0, 7.0)
        player.deltaMovement = Vec3(0.2, -0.4, 0.1)
        level.addNewPlayer(player)
        player.connection.handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket())
        createdPlayers += player
        return player
    }

    private fun respawn(player: ServerPlayer): ServerPlayer {
        val respawned = player.level().server.playerList.respawn(player, false, Entity.RemovalReason.KILLED)
        respawned.connection.player = respawned
        respawned.connection.handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket())
        createdPlayers += respawned
        return respawned
    }

    private fun isolated(helper: GameTestHelper, action: (ServerLevel, BossFightState, ServerPlayer) -> Unit) = helper.whenBossArenaReady {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val state = BossFightState.get(arena.server)
        val progress = ColorProgressState.get(arena.server)
        val colors = progress.unlocked.toSet()
        val unlocked = state.bossContentUnlocked
        val active = state.fightActive
        val defeated = state.defeatedOnce
        val phase = state.currentPhase
        val damage = state.phaseCumulativeDamage
        val summons = state.summonAliveIds
        val reentry = state.awaitingReentry
        val startTick = state.phaseStartTick
        val transition = state.transitionStage
        val transitionTick = state.transitionStartTick
        val waves = state.tntWavesSpawned
        val entities = arena.allEntities.map { it.uuid }.toSet()
        val player = player(helper.level)
        try {
            DyeColor.entries.forEach(progress::removeUnlocked)
            state.bossContentUnlocked = false
            state.fightActive = false
            state.summonAliveIds = emptySet()
            action(arena, state, player)
            helper.succeed()
        } finally {
            createdPlayers.forEach {
                if (arena.server.playerList.getPlayer(it.uuid) === it) arena.server.playerList.remove(it) else it.discard()
            }
            createdPlayers.clear()
            channels.forEach { it.finishAndReleaseAll() }
            channels.clear()
            arena.allEntities.toList().filter { it.uuid !in entities }.forEach { it.discard() }
            DyeColor.entries.forEach(progress::removeUnlocked)
            colors.forEach(progress::unlock)
            state.bossContentUnlocked = unlocked
            state.fightActive = active
            state.defeatedOnce = defeated
            state.currentPhase = phase
            state.phaseCumulativeDamage = damage
            state.summonAliveIds = summons
            state.awaitingReentry = reentry
            state.phaseStartTick = startTick
            state.transitionStage = transition
            state.transitionStartTick = transitionTick
            state.tntWavesSpawned = waves
        }
    }
}
