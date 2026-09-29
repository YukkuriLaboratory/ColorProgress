package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.server.level.ClientInformation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.entity.EntityReference
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.NeutralMob
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.ai.memory.MemoryModuleType
import net.minecraft.world.entity.ai.memory.MemoryStatus
import net.minecraft.world.entity.schedule.Activity
import net.minecraft.world.level.GameType
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossSummonMaintainer
import net.yukulab.colorprogress.boss.BossSummonSpawner
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModEntities
import java.util.UUID

class BossSummonTargetingGameTest {
    private fun inArena(helper: GameTestHelper, action: (ServerLevel, GontaroEntity) -> Unit) = helper.whenBossArenaReady {
        val arena = checkNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val previous = arena.allEntities.map { it.uuid }.toSet()
        val state = BossFightState.get(arena.server)
        val active = state.fightActive
        try {
            state.fightActive = false
            val boss = GontaroEntity(ModEntities.GONTARO, arena)
            boss.setPos(2.5, 5.0, 0.5)
            boss.isNoAi = true
            check(arena.addFreshEntity(boss))
            action(arena, boss)
        } finally {
            state.fightActive = active
            arena.allEntities.toList().filter { it.uuid !in previous }.forEach { it.discard() }
        }
        helper.succeed()
    }

    private fun player(arena: ServerLevel, x: Double, mode: GameType = GameType.SURVIVAL): ServerPlayer {
        val player = ServerPlayer(arena.server, arena, GameProfile(UUID.randomUUID(), "summon_target"), ClientInformation.createDefault())
        val connection = Connection(PacketFlow.SERVERBOUND)
        EmbeddedChannel(connection)
        player.connection = ServerGamePacketListenerImpl(
            arena.server,
            connection,
            player,
            CommonListenerCookie.createInitial(player.gameProfile, false),
        )
        player.setGameMode(mode)
        player.setPos(x, 5.0, 0.5)
        arena.addNewPlayer(player)
        return player
    }

    private fun mob(level: ServerLevel, type: EntityType<out Mob>, tagged: Boolean = true): Mob =
        checkNotNull(type.create(level, EntitySpawnReason.EVENT)).also {
            it.setPos(0.5, 5.0, 0.5)
            it.isNoGravity = true
            it.getAttribute(Attributes.MOVEMENT_SPEED)?.baseValue = 0.0
            it.setPersistenceRequired()
            if (tagged) it.addTag(BossSummonSpawner.SUMMON_TAG)
            check(level.addFreshEntity(it))
        }

    private fun tick(mob: Mob, count: Int = 1, afterEach: () -> Unit = {}) {
        val level = mob.level() as ServerLevel
        val position = mob.position()
        repeat(count) {
            // Run vanilla sensing, goals and brain activities. Only movement is held fixed;
            // no test-side target assignment or controller maintenance runs here.
            level.tickNonPassenger(mob)
            mob.setPos(position)
            mob.deltaMovement = Vec3.ZERO
            afterEach()
        }
    }

    private fun assertTarget(mob: Mob, expected: LivingEntity?) {
        check(mob.target === expected && mob.targetUnchecked === expected) { "${mob.type} has an unexpected goal target" }
        if (mob.brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
            check(mob.brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) === expected) {
                "${mob.type} has an unexpected raw brain attack target"
            }
        }
        if (mob.brain.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.REGISTERED)) {
            check(mob.brain.getMemory(MemoryModuleType.ANGRY_AT).orElse(null) == expected?.uuid) {
                "${mob.type} has an inconsistent brain anger target"
            }
        }
        if (mob is NeutralMob) {
            check(EntityReference.getLivingEntity(mob.persistentAngerTarget, mob.level()) === expected) {
                "${mob.type} has an inconsistent persistent anger target"
            }
        }
    }

    @GameTest
    fun brainSummonsKeepPlayersOverCloserBosses(helper: GameTestHelper) = inArena(helper) { arena, boss ->
        val player = player(arena, 10.5)
        for (type in listOf(EntityTypes.ZOGLIN, EntityTypes.PIGLIN_BRUTE)) {
            val summon = mob(arena, type)
            check(summon.distanceToSqr(boss) < summon.distanceToSqr(player))
            check(!summon.canAttack(boss) && summon.canAttack(player))
            tick(summon, 80) { assertTarget(summon, player) }
            check(summon.brain.isActive(Activity.FIGHT)) { "The actual brain must enter its fight activity" }
            summon.discard()
        }
    }

    @GameTest
    fun oldBrainTargetsAreRepairedBeforeCombat(helper: GameTestHelper) = inArena(helper) { arena, boss ->
        val player = player(arena, 10.5)
        for (type in listOf(EntityTypes.ZOGLIN, EntityTypes.PIGLIN_BRUTE)) {
            val summon = mob(arena, type)
            summon.brain.setMemory(MemoryModuleType.ATTACK_TARGET, boss)
            summon.brain.setMemory(MemoryModuleType.ANGRY_AT, boss.uuid)
            summon.brain.setActiveActivityToFirstValid(listOf(Activity.FIGHT, Activity.IDLE))
            check(summon.brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) === boss)
            tick(summon) { assertTarget(summon, player) }
            tick(summon, 40) { assertTarget(summon, player) }
            summon.discard()
        }
    }

    @GameTest
    fun nonPlayerRetaliationDoesNotReplacePlayerTargets(helper: GameTestHelper) = inArena(helper) { arena, _ ->
        val player = player(arena, 10.5)
        val attacker = mob(arena, EntityTypes.ZOMBIE, tagged = false)
        attacker.setPos(2.5, 5.0, 0.5)
        attacker.isNoAi = true
        val restrictions = AutoConfig.getConfigHolder(ModConfig::class.java).config.restrictions
        val bossDamage = restrictions.bossDamage
        try {
            // The brute's normal yellow unlock gate must not prevent the hit used to provoke retaliation.
            restrictions.bossDamage = false
            for (type in listOf(EntityTypes.ZOGLIN, EntityTypes.PIGLIN_BRUTE, EntityTypes.ZOMBIFIED_PIGLIN, EntityTypes.SKELETON)) {
                val summon = mob(arena, type)
                tick(summon, 5) { assertTarget(summon, player) }
                check(summon.hurtServer(arena, summon.damageSources().mobAttack(attacker), 1.0f)) {
                    "$type must receive the test attacker hit; health=${summon.health}, cooldown=${summon.damageCooldownTime}"
                }
                tick(summon, 60) { assertTarget(summon, player) }
                // Direct target broadcasts from another mob must also pass the same restriction.
                summon.target = attacker
                check(summon.targetUnchecked == null) { "$type retained a rejected target: ${summon.targetUnchecked}" }
                tick(summon) { assertTarget(summon, player) }
                summon.discard()
            }
        } finally {
            restrictions.bossDamage = bossDamage
        }
    }

    @GameTest
    fun invalidPlayersAreReplacedAndAbsentTargetsAreCleared(helper: GameTestHelper) = inArena(helper) { arena, _ ->
        for (type in listOf(EntityTypes.ZOGLIN, EntityTypes.PIGLIN_BRUTE, EntityTypes.ZOMBIFIED_PIGLIN)) {
            val first = player(arena, 4.5)
            val second = player(arena, 8.5)
            val third = player(arena, 12.5)
            val summon = mob(arena, type)
            tick(summon) { assertTarget(summon, first) }
            first.setGameMode(GameType.CREATIVE)
            tick(summon) { assertTarget(summon, second) }
            second.health = 0.0f
            tick(summon) { assertTarget(summon, third) }
            third.setGameMode(GameType.ADVENTURE)
            tick(summon) { assertTarget(summon, null) }
            first.setGameMode(GameType.SPECTATOR)
            tick(summon, 30) { assertTarget(summon, null) }
            third.setGameMode(GameType.SURVIVAL)
            tick(summon) { assertTarget(summon, third) }
            listOf(first, second, third, summon).forEach { it.discard() }
        }
    }

    @GameTest
    fun vexChargesFromBelowFloorWithPeriodicMaintenance(helper: GameTestHelper) = inArena(helper) { arena, boss ->
        val target = player(arena, 10.5)
        target.setPos(10.5, 1.0, 0.5)
        val vex = checkNotNull(EntityTypes.VEX.create(arena, EntitySpawnReason.EVENT))
        vex.setPos(0.5, 0.8, 0.5)
        vex.isNoGravity = true
        vex.random.setSeed(40L)
        vex.addTag(BossSummonSpawner.SUMMON_TAG)
        check(arena.addFreshEntity(vex))
        var charged = false
        var reachedPlayer = false
        repeat(240) { tick ->
            if (tick % BossSummonMaintainer.MAINTENANCE_INTERVAL.toInt() == 0) {
                BossSummonMaintainer.maintain(arena, boss, setOf(vex.uuid), listOf(target))
            }
            arena.tickNonPassenger(vex)
            charged = charged || vex.isCharging
            reachedPlayer = reachedPlayer || vex.boundingBox.intersects(target.boundingBox)
        }
        check(charged && reachedPlayer) { "Vex must charge through the floor and reach its target with maintenance enabled" }
        assertTarget(vex, target)
    }

    @GameTest
    fun normalAndOutsideArenaMobsRetainVanillaTargeting(helper: GameTestHelper) = inArena(helper) { arena, boss ->
        val ordinary = mob(arena, EntityTypes.ZOGLIN, tagged = false)
        check(ordinary.canAttack(boss))
        ordinary.brain.setMemory(MemoryModuleType.ATTACK_TARGET, boss)
        tick(ordinary, 40)
        check(ordinary.brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) === boss) {
            "An ordinary zoglin must retain its non-player target"
        }
        val outside = mob(helper.level, EntityTypes.ZOGLIN)
        val outsideTarget = mob(helper.level, EntityTypes.ZOMBIE, tagged = false)
        val outsidePosition = Vec3.atBottomCenterOf(helper.absolutePos(BlockPos(1, 5, 1)))
        outside.setPos(outsidePosition)
        outsideTarget.setPos(outsidePosition.add(2.0, 0.0, 0.0))
        try {
            check(outside.canAttack(outsideTarget)) { "A tag alone must not change mobs outside the arena" }
            outside.brain.setMemory(MemoryModuleType.ATTACK_TARGET, outsideTarget)
            tick(outside, 40)
            check(outside.brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) === outsideTarget)
        } finally {
            outside.discard()
            outsideTarget.discard()
        }
    }
}
