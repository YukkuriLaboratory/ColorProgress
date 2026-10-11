package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import com.mojang.serialization.JsonOps
import io.netty.channel.embedded.EmbeddedChannel
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket
import net.minecraft.server.level.ClientInformation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.ExperienceOrb
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.item.PrimedTnt
import net.minecraft.world.entity.monster.Shulker
import net.minecraft.world.entity.monster.cubemob.Slime
import net.minecraft.world.entity.projectile.arrow.Arrow
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.storage.ServerLevelData
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.BossSummonSpawner
import net.yukulab.colorprogress.boss.BossTntWaves
import net.yukulab.colorprogress.boss.GontaroBreathEntity
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.boss.SummonFlags
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModEntities
import java.util.UUID

class BossFightGameTest {
    private fun encounter(helper: GameTestHelper, action: (ServerLevel, BossFightState, GontaroEntity) -> Unit) =
        helper.whenBossArenaReady { readyEncounter(helper, action) }

    private fun readyEncounter(helper: GameTestHelper, action: (ServerLevel, BossFightState, GontaroEntity) -> Unit) {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val state = BossFightState.get(arena.server)
        val previous = arena.allEntities.map { it.uuid }.toSet()
        val unlocked = state.bossContentUnlocked
        val defeated = state.defeatedOnce
        val exit = state.exitPortalPos
        val waves = state.tntWavesSpawned
        val clock = arena.server.overworld().levelData as ServerLevelData
        val gameTime = clock.gameTime
        val returnVolume = ToriiStructure.volumePositions(ToriiStructure.RETURN_ANCHOR).associateWith(arena::getBlockState)
        try {
            state.fightActive = false
            state.bossContentUnlocked = true
            BossFightController.start(arena.server)
            val boss = arena.allEntities.filterIsInstance<GontaroEntity>().single()
            state.summonAliveIds.forEach { arena.getEntity(it)?.discard() }
            state.summonAliveIds = emptySet()
            action(arena, state, boss)
        } finally {
            state.fightActive = false
            state.currentPhase = 1
            state.phaseCumulativeDamage = 0f
            state.transitionStage = 0
            state.summonAliveIds = emptySet()
            state.bossContentUnlocked = unlocked
            state.defeatedOnce = defeated
            state.exitPortalPos = exit
            state.tntWavesSpawned = waves
            clock.setGameTime(gameTime)
            returnVolume.forEach { (pos, block) -> arena.setBlock(pos, block, 3) }
            arena.allEntities.toList().filter { it.uuid !in previous }.forEach { it.discard() }
        }
        helper.succeed()
    }

    private fun player(arena: ServerLevel): ServerPlayer {
        val player = ServerPlayer(arena.server, arena, GameProfile(UUID.randomUUID(), "fighter"), ClientInformation.createDefault())
        val connection = Connection(PacketFlow.SERVERBOUND)
        EmbeddedChannel(connection)
        player.connection = net.minecraft.server.network.ServerGamePacketListenerImpl(
            arena.server,
            connection,
            player,
            CommonListenerCookie.createInitial(player.gameProfile, false),
        )
        player.setGameMode(GameType.SURVIVAL)
        player.setPos(-15.0, 2.0, -15.0)
        arena.addNewPlayer(player)
        player.connection.handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket())
        check(player.connection.hasClientLoaded())
        return player
    }

    private fun shoot(boss: GontaroEntity, amount: Float): Boolean {
        val arrow = Arrow(EntityTypes.ARROW, boss.level())
        return boss.hurtServer(boss.level() as ServerLevel, boss.damageSources().arrow(arrow, null), amount)
    }

    @GameTest
    fun damageCapAndTransition(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        player(arena)
        check(shoot(boss, 500f))
        check(boss.health == 600f && state.phaseCumulativeDamage == 40f && state.currentPhase == 1)
        check(state.transitionStage == 1 && state.summonAliveIds.isEmpty() && boss.isBarrierActive())
        val clock = arena.server.overworld().levelData as ServerLevelData
        val start = state.transitionStartTick
        for (tick in 0L..(BossFightController.TRANSITION_TICKS - 1L)) {
            clock.setGameTime(start + tick)
            BossFightController.tick(arena.server)
            check(!shoot(boss, 500f) && boss.health == 600f && boss.isBarrierActive())
            check(state.summonAliveIds.isEmpty()) { "Summons appeared before the transition tick count" }
            check(state.currentPhase == if (tick < BossFightController.SKY_REVEAL_TICKS) 1 else 2) { "Sky changed outside the reveal tick" }
        }
        clock.setGameTime(start + BossFightController.TRANSITION_TICKS)
        BossFightController.tick(arena.server)
        check(state.transitionStage == 0 && state.phaseCumulativeDamage == 0f && state.currentPhase == 2)
        check(boss.getSyncedPhase() == 2 && state.summonAliveIds.size == 8)
        check(!shoot(boss, 5f) && boss.health == 600f && boss.isBarrierActive())
    }

    @GameTest
    fun meleeRejected(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        check(!boss.hurtServer(arena, boss.damageSources().generic(), 10f))
        check(boss.health == 640f && state.phaseCumulativeDamage == 0f)
    }

    @GameTest
    fun tntDetonationClearsPhase(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        state.currentPhase = BossPhase.RED.number
        state.tntWavesSpawned = BossTntWaves.WAVE_COUNT
        val tnt = PrimedTnt(EntityTypes.TNT, arena)
        tnt.setPos(8.0, 1.0, 8.0)
        tnt.addTag(BossSummonSpawner.SUMMON_TAG)
        arena.addFreshEntity(tnt)
        state.summonAliveIds = setOf(tnt.uuid)
        check(!shoot(boss, 5f))
        tnt.fuse = 1
        tnt.tick()
        check(tnt.isRemoved && boss.health == 640f && state.phaseCumulativeDamage == 0f) {
            "The last TNT must not damage its own boss after opening the gate"
        }
        check(shoot(boss, 5f))
        check(state.summonAliveIds.isEmpty() && boss.health == 635f && state.currentPhase == 5)
    }

    @GameTest
    fun tntThreeWavesKeepGateClosedBetweenExplosions(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        player(arena)
        state.currentPhase = BossPhase.PINK.number
        check(shoot(boss, 40f))
        val transitionClock = arena.server.overworld().levelData as ServerLevelData
        transitionClock.setGameTime(state.transitionStartTick + BossFightController.TRANSITION_TICKS)
        BossFightController.tick(arena.server)
        check(state.currentPhase == BossPhase.RED.number)
        val clock = arena.server.overworld().levelData as ServerLevelData
        val phaseStart = state.phaseStartTick
        val patterns = mutableListOf<Set<Pair<Double, Double>>>()
        repeat(BossTntWaves.WAVE_COUNT) { wave ->
            if (wave > 0) {
                clock.setGameTime(phaseStart + wave * BossTntWaves.INTERVAL_TICKS)
                BossFightController.tick(arena.server)
            }
            check(state.tntWavesSpawned == wave + 1 && boss.isBarrierActive())
            val entities = state.summonAliveIds.mapNotNull(arena::getEntity)
            check(entities.size == BossTntWaves.positions(wave).size)
            check(entities.all { it is PrimedTnt })
            patterns += entities.map { it.x to it.z }.toSet()
            entities.forEach { it.discard() }
            if (wave < BossTntWaves.WAVE_COUNT - 1) {
                check(!shoot(boss, 5f)) { "Boss must stay protected while another wave is pending" }
                check(state.summonAliveIds.isEmpty() && boss.isBarrierActive())
            }
        }
        check(patterns.toSet().size == 3) { "Every wave must move the refuge" }
        check(shoot(boss, 5f) && !boss.isBarrierActive() && boss.health == 595f)
        BossFightController.tick(arena.server)
        check(state.summonAliveIds.isEmpty() && state.tntWavesSpawned == 3)
    }

    @GameTest
    fun redSavedStateResumesOnlyThePendingFinalWave(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        player(arena)
        state.currentPhase = BossPhase.RED.number
        state.tntWavesSpawned = 2
        state.phaseStartTick = arena.server.overworld().gameTime - 2 * BossTntWaves.INTERVAL_TICKS
        val previousWave = PrimedTnt(EntityTypes.TNT, arena)
        previousWave.setPos(0.0, 16.0, 0.0)
        previousWave.addTag(BossSummonSpawner.SUMMON_TAG)
        arena.addFreshEntity(previousWave)
        state.summonAliveIds = setOf(previousWave.uuid)
        val saved = BossFightState.CODEC.encodeStart(JsonOps.INSTANCE, state).getOrThrow()
        val reloaded = BossFightState.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow()
        val storage = arena.server.overworld().dataStorage
        storage.set(BossFightState.TYPE, reloaded)
        boss.setBarrierActive(false)
        try {
            BossFightController.tick(arena.server)
            check(reloaded.tntWavesSpawned == 2 && reloaded.summonAliveIds == setOf(previousWave.uuid)) {
                "A delayed previous wave must finish before the pending final wave spawns"
            }
            check(boss.isBarrierActive()) { "Reloaded encounter must restore its barrier" }
            previousWave.discard()
            BossFightController.tick(arena.server)
            check(reloaded.tntWavesSpawned == 3 && boss.isBarrierActive())
            val finalWave = reloaded.summonAliveIds.mapNotNull(arena::getEntity)
            check(finalWave.map { it.x to it.z }.toSet() == BossTntWaves.positions(2).map { it.x to it.z }.toSet())
            val ids = reloaded.summonAliveIds
            BossFightController.tick(arena.server)
            check(reloaded.summonAliveIds == ids) { "Reload must not duplicate the final wave" }
            finalWave.forEach { it.discard() }
            check(shoot(boss, 5f) && !boss.isBarrierActive() && reloaded.tntWavesSpawned == 3)
        } finally {
            reloaded.summonAliveIds.mapNotNull(arena::getEntity).forEach { it.discard() }
            storage.set(BossFightState.TYPE, state)
        }
    }

    @GameTest
    fun tntTimeoutCancelsPendingWaves(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        player(arena)
        state.currentPhase = BossPhase.RED.number
        state.tntWavesSpawned = 1
        state.phaseStartTick = arena.server.overworld().gameTime - 24001
        BossFightController.tick(arena.server)
        check(state.tntWavesSpawned == 3 && state.summonAliveIds.isEmpty() && !boss.isBarrierActive())
        check(shoot(boss, 5f))
        BossFightController.tick(arena.server)
        check(state.summonAliveIds.isEmpty())
    }

    @GameTest
    fun tntRefugesSurviveRealFallingExplosions(helper: GameTestHelper) = encounter(helper) { arena, _, _ ->
        repeat(BossTntWaves.WAVE_COUNT) { wave ->
            val safe = player(arena)
            safe.setPos(BossTntWaves.safeCenter(wave))
            val edge = player(arena)
            val center = BossTntWaves.safeCenter(wave)
            edge.setPos(center.x + 3.0, center.y, center.z)
            val exposed = player(arena)
            val first = BossTntWaves.positions(wave).first()
            exposed.setPos(first.x, 1.0, first.z)
            val tnt = BossTntWaves.spawn(arena, wave)
            val columns = tnt.associate { it.uuid to (it.x to it.z) }
            try {
                repeat(BossTntWaves.FUSE_TICKS) {
                    tnt.filter { !it.isRemoved }.forEach {
                        it.tick()
                        check(columns[it.uuid] == (it.x to it.z)) { "Neighbor explosions moved scheduled TNT into another column" }
                    }
                }
                check(tnt.all { it.isRemoved })
                check(safe.health == 20f) { "Wave $wave hit its refuge: health=${safe.health}" }
                check(edge.health < 20f) { "Wave $wave must hurt players three blocks outside the narrow refuge" }
                check(exposed.health < 20f) { "Wave $wave must remain dangerous outside its refuge" }
                println(
                    "TNT wave=$wave count=" + tnt.size + " refuge=" + safe.position() + " health=" + safe.health +
                        " edge=" + edge.health + " exposed=" + exposed.health,
                )
            } finally {
                tnt.forEach { it.discard() }
                safe.discard()
                edge.discard()
                exposed.discard()
            }
        }
    }

    @GameTest
    fun chargedCreeperSurvivesDetonationUntilKilled(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        state.currentPhase = BossPhase.LIME.number
        val creeper = requireNotNull(EntityTypes.CREEPER.create(arena, EntitySpawnReason.EVENT))
        BossSummonSpawner.applyFlags(creeper, SummonFlags(charged = true), arena)
        check(creeper.isPowered)
        creeper.setPos(0.0, 2.0, 0.0)
        creeper.addTag(BossSummonSpawner.SUMMON_TAG)
        creeper.isNoAi = true
        arena.addFreshEntity(creeper)
        state.summonAliveIds = setOf(creeper.uuid)
        check(!shoot(boss, 5f))
        creeper.ignite()
        repeat(30) { creeper.tick() }
        check(creeper.isAlive && !creeper.isRemoved && !creeper.isIgnited)
        check(!shoot(boss, 5f) && boss.isBarrierActive())
        check(creeper.hurtServer(arena, creeper.damageSources().generic(), 1000f))
        check(shoot(boss, 5f) && boss.health == 635f && state.summonAliveIds.isEmpty())
    }

    private fun largeSummonedSlime(arena: ServerLevel): Slime =
        requireNotNull(EntityTypes.SLIME.create(arena, EntitySpawnReason.EVENT)).also {
            it.setSize(6, true)
            it.isNoAi = true
            it.isNoGravity = true
            it.setPos(0.0, 4.0, 0.0)
            it.addTag(BossSummonSpawner.SUMMON_TAG)
            check(arena.addFreshEntity(it))
        }

    private fun killAndSplit(slime: Slime, arena: ServerLevel) {
        check(slime.hurtServer(arena, slime.damageSources().generic(), 1000f))
        repeat(20) { slime.baseTick() }
        check(slime.isRemoved)
    }

    @GameTest
    fun splitSlimeChildrenKeepTheDamageGateClosed(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        val parent = largeSummonedSlime(arena)
        check(parent.uuid in state.summonAliveIds)
        check(parent.hurtServer(arena, parent.damageSources().generic(), 1000f))
        check(!parent.isAlive && !parent.isRemoved)
        check(!shoot(boss, 5f) && boss.isBarrierActive()) { "The death animation must not open the gate before splitting" }
        repeat(20) { parent.baseTick() }
        val children = state.summonAliveIds.mapNotNull(arena::getEntity).filterIsInstance<Slime>().filter { it.isAlive }
        check(children.size in 2..4 && children.all { it.size == 3 && BossSummonSpawner.SUMMON_TAG in it.entityTags() })
        check(!shoot(boss, 5f) && state.summonAliveIds == children.map { it.uuid }.toSet())
        children.forEach { killAndSplit(it, arena) }
        val grandchildren = state.summonAliveIds.mapNotNull(arena::getEntity).filterIsInstance<Slime>().filter { it.isAlive }
        check(grandchildren.size >= children.size * 2 && grandchildren.all { it.size == 1 })
        check(!shoot(boss, 5f)) { "All descendants must be defeated" }
        grandchildren.forEach { check(it.hurtServer(arena, it.damageSources().generic(), 1000f)) }
        check(shoot(boss, 5f) && state.summonAliveIds.isEmpty() && !boss.isBarrierActive())
    }

    @GameTest
    fun timeoutAndRetreatClearSplitSlimesWithoutCreatingMore(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        val fighter = player(arena)
        val parent = largeSummonedSlime(arena)
        killAndSplit(parent, arena)
        val children = state.summonAliveIds.mapNotNull(arena::getEntity).filterIsInstance<Slime>().filter { it.isAlive }
        check(children.isNotEmpty())
        state.phaseStartTick = arena.server.overworld().gameTime - 24001
        BossFightController.tick(arena.server)
        check(children.all { it.isRemoved } && state.summonAliveIds.isEmpty())
        val dyingParent = largeSummonedSlime(arena)
        check(dyingParent.hurtServer(arena, dyingParent.damageSources().generic(), 1000f))
        check(!dyingParent.isRemoved && !shoot(boss, 5f))
        fighter.setGameMode(GameType.SPECTATOR)
        BossFightController.tick(arena.server)
        check(dyingParent.isRemoved && state.summonAliveIds.isEmpty() && state.awaitingReentry)
        check(arena.allEntities.none { it is Slime && BossSummonSpawner.SUMMON_TAG in it.entityTags() }) {
            "Forced cleanup must not split a parent that is already dying"
        }
    }

    @GameTest
    fun forcedProgression(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        player(arena)
        val zombie = requireNotNull(EntityTypes.ZOMBIE.create(arena, EntitySpawnReason.EVENT))
        arena.addFreshEntity(zombie)
        state.summonAliveIds = setOf(zombie.uuid)
        state.currentPhase = 3
        state.phaseStartTick = arena.server.overworld().gameTime - 24001
        BossFightController.tick(arena.server)
        check(zombie.isRemoved && state.summonAliveIds.isEmpty() && state.currentPhase == 3)
        check(shoot(boss, 5f) && boss.health == 635f)
    }

    @GameTest
    fun allDeadReset(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
        val spectator = player(arena)
        spectator.setGameMode(GameType.SPECTATOR)
        val zombie = requireNotNull(EntityTypes.ZOMBIE.create(arena, EntitySpawnReason.EVENT))
        arena.addFreshEntity(zombie)
        state.summonAliveIds = setOf(zombie.uuid)
        state.currentPhase = 6
        state.tntWavesSpawned = 2
        state.phaseCumulativeDamage = 17f
        boss.health = 423f
        BossFightController.tick(arena.server)
        check(state.currentPhase == 1 && state.phaseCumulativeDamage == 0f && state.summonAliveIds.isEmpty())
        check(boss.health == 640f && boss.getSyncedPhase() == 1 && state.fightActive)
        check(zombie.isRemoved && state.awaitingReentry && state.tntWavesSpawned == 0 && !boss.isBarrierActive())
        spectator.setGameMode(GameType.SURVIVAL)
        BossFightController.tick(arena.server)
        check(!state.awaitingReentry && state.summonAliveIds.size == 8)
        val ids = state.summonAliveIds
        BossFightController.tick(arena.server)
        check(state.summonAliveIds == ids)
    }

    @GameTest
    fun breathIntervalFiresEverySurvival(helper: GameTestHelper) = encounter(helper) { arena, state, _ ->
        val first = player(arena)
        val second = player(arena)
        second.setPos(18.0, 2.0, -15.0)
        check(first.gameMode() == GameType.SURVIVAL && second.gameMode() == GameType.SURVIVAL)
        state.phaseStartTick = arena.server.overworld().gameTime - 100
        val zombie = requireNotNull(EntityTypes.ZOMBIE.create(arena, EntitySpawnReason.EVENT))
        arena.addFreshEntity(zombie)
        state.summonAliveIds = setOf(zombie.uuid)
        BossFightController.tick(arena.server)
        val breaths = arena.allEntities.filterIsInstance<GontaroBreathEntity>()
        check(breaths.size == 2)
        check(breaths.any { it.deltaMovement.x < 0 } && breaths.any { it.deltaMovement.x > 0 })
        check(state.summonAliveIds == setOf(zombie.uuid))
    }

    @GameTest
    fun finalPhaseDefeatsWithoutSpill(helper: GameTestHelper) = encounter(helper) { _, state, boss ->
        state.currentPhase = 16
        state.phaseCumulativeDamage = 35f
        boss.health = 5f
        check(shoot(boss, 1000f))
        check(!state.fightActive && state.defeatedOnce && boss.isRemoved)
        check(state.currentPhase == 16 && state.phaseCumulativeDamage == 40f)
        check(state.summonAliveIds.isEmpty())
    }

    @GameTest
    fun spawnFlagsAndNoDrops(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val shulker = requireNotNull(EntityTypes.SHULKER.create(arena, EntitySpawnReason.EVENT))
        BossSummonSpawner.applyFlags(shulker, SummonFlags(shulkerColor = DyeColor.MAGENTA), arena)
        check(shulker.color == DyeColor.MAGENTA)
        val drowned = requireNotNull(EntityTypes.DROWNED.create(arena, EntitySpawnReason.EVENT))
        BossSummonSpawner.applyFlags(drowned, SummonFlags(trident = true), arena)
        check(drowned.mainHandItem.`is`(Items.TRIDENT))
        drowned.addTag(BossSummonSpawner.SUMMON_TAG)
        drowned.setDropChance(EquipmentSlot.MAINHAND, 1f)
        arena.addFreshEntity(drowned)
        val before = arena.allEntities.filter { it is ItemEntity || it is ExperienceOrb }.map { it.uuid }.toSet()
        check(drowned.hurtServer(arena, drowned.damageSources().genericKill(), 1000f))
        check(!drowned.isAlive)
        check(arena.allEntities.filter { it is ItemEntity || it is ExperienceOrb }.map { it.uuid }.toSet() == before)
        val ids = BossSummonSpawner.spawn(arena, boss, BossPhase.GRAY).map { it.uuid }.toSet()
        check(ids.size == 12)
        check(ids.mapNotNull(arena::getEntity).count { it.isPassenger } == 8)
        check(ids.mapNotNull(arena::getEntity).all { it.x in -14.0..15.0 && it.z in -14.0..15.0 })
    }

    @GameTest
    fun invincibilityGate(helper: GameTestHelper) = helper.whenBossArenaReady {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val state = BossFightState.get(arena.server)
        val boss = GontaroEntity(ModEntities.GONTARO, arena)
        boss.setPos(8.0, 7.0, 8.0)
        arena.addFreshEntity(boss)
        try {
            state.fightActive = true
            val zombie = requireNotNull(EntityTypes.ZOMBIE.create(arena, EntitySpawnReason.EVENT))
            arena.addFreshEntity(zombie)
            state.summonAliveIds = setOf(zombie.uuid)
            check(!boss.hurtServer(arena, boss.damageSources().generic(), 5f))
            check(!shoot(boss, 5f))
            check(boss.health == 640f)
        } finally {
            state.fightActive = false
            state.summonAliveIds.forEach { arena.getEntity(it)?.discard() }
            state.summonAliveIds = emptySet()
            boss.discard()
        }
        helper.succeed()
    }
}
