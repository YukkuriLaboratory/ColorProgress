package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import net.fabricmc.fabric.api.gametest.v1.GameTest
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
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.animal.golem.IronGolem
import net.minecraft.world.entity.monster.Silverfish
import net.minecraft.world.entity.monster.Vex
import net.minecraft.world.entity.monster.illager.Pillager
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.storage.ServerLevelData
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.BossSummonMaintainer
import net.yukulab.colorprogress.boss.BossSummonSpawner
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.BossArenaGeometry
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModEntities
import java.util.UUID

class BossSummonMaintenanceGameTest {
    private fun encounter(helper: GameTestHelper, action: (ServerLevel, BossFightState, GontaroEntity) -> Unit) {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val state = BossFightState.get(arena.server)
        val previous = arena.allEntities.map { it.uuid }.toSet()
        val active = state.fightActive
        val phase = state.currentPhase
        val damage = state.phaseCumulativeDamage
        val summons = state.summonAliveIds
        val awaiting = state.awaitingReentry
        val phaseStart = state.phaseStartTick
        val clock = arena.server.overworld().levelData as ServerLevelData
        val gameTime = clock.gameTime
        try {
            state.fightActive = false
            state.currentPhase = 1
            state.phaseCumulativeDamage = 0f
            state.summonAliveIds = emptySet()
            state.awaitingReentry = false
            state.phaseStartTick = gameTime
            val boss = GontaroEntity(ModEntities.GONTARO, arena)
            boss.setPos(8.0, 7.0, 8.0)
            check(arena.addFreshEntity(boss))
            action(arena, state, boss)
        } finally {
            state.fightActive = active
            state.currentPhase = phase
            state.phaseCumulativeDamage = damage
            state.summonAliveIds = summons
            state.awaitingReentry = awaiting
            state.phaseStartTick = phaseStart
            clock.setGameTime(gameTime)
            arena.allEntities.toList().filter { it.uuid !in previous }.forEach { it.discard() }
        }
        helper.succeed()
    }

    private fun player(arena: ServerLevel): ServerPlayer {
        val player = ServerPlayer(arena.server, arena, GameProfile(UUID.randomUUID(), "maintainer"), ClientInformation.createDefault())
        val connection = Connection(PacketFlow.SERVERBOUND)
        EmbeddedChannel(connection)
        player.connection = ServerGamePacketListenerImpl(
            arena.server,
            connection,
            player,
            CommonListenerCookie.createInitial(player.gameProfile, false),
        )
        player.setGameMode(GameType.SURVIVAL)
        player.setPos(-15.0, 2.0, -15.0)
        arena.addNewPlayer(player)
        return player
    }

    private fun vex(arena: ServerLevel, position: Vec3): Vex = Vex(EntityTypes.VEX, arena).also {
        it.setPos(position)
        it.addTag(BossSummonSpawner.SUMMON_TAG)
        it.setPersistenceRequired()
        it.setNoGravity(true)
        it.deltaMovement = Vec3.ZERO
        check(arena.addFreshEntity(it))
    }

    @GameTest
    fun pillagerSpawnedWithCrossbow(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val ids = BossSummonSpawner.spawn(arena, boss, BossPhase.BROWN).map { it.uuid }.toSet()
        val pillagers = ids.mapNotNull(arena::getEntity).filterIsInstance<Pillager>()
        check(ids.size == 8 && pillagers.size == 4) { "Expected eight summons including four pillagers" }
        check(pillagers.all { it.mainHandItem.`is`(Items.CROSSBOW) }) { "T-A: pillagers must spawn holding crossbows" }
    }

    @GameTest
    fun summonsReacquireNearestPlayer(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val player = player(arena)
        val ids = BossSummonSpawner.spawn(arena, boss, BossPhase.LIGHT_GRAY).map { it.uuid }.toSet()
        val entities = ids.mapNotNull(arena::getEntity)
        val golems = entities.filterIsInstance<IronGolem>()
        check(golems.size == 4)
        golems.forEach {
            it.target = null
            it.setPersistentAngerTarget(null)
        }
        BossSummonMaintainer.maintain(arena, boss, ids, listOf(player))
        check(golems.all { it.target === player }) { "T-B: golems must reacquire player targets" }
        check(golems.all { EntityReference.getLivingEntity(it.persistentAngerTarget, arena) === player }) {
            "T-B: persistent anger must resolve to the player"
        }
        check(golems.all { it.persistentAngerEndTime > arena.gameTime }) { "T-B: anger timer must be active" }
        check(entities.filterIsInstance<Silverfish>().first().target === player) { "T-B: silverfish must also target the player" }
    }

    @GameTest
    fun escapedFlyerClampedInside(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val vex = vex(arena, Vec3(20.5, 10.0, 8.5))
        vex.noPhysics = true
        vex.deltaMovement = Vec3(0.3, -0.2, 0.1)
        BossSummonMaintainer.maintain(arena, boss, setOf(vex.uuid), emptyList())
        check(BossArenaGeometry.contains(vex.boundingBox)) { "Escaped vex must be fully inside after one maintenance pass" }
        check(vex.deltaMovement == Vec3.ZERO) { "Boundary correction must clear escaping momentum" }
    }

    @GameTest
    fun vexIntersectingAnyWallIsCorrected(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        for (position in listOf(Vec3(-17.1, 2.0, 8.5), Vec3(17.9, 2.0, 8.5), Vec3(8.5, 2.0, -17.1), Vec3(8.5, 2.0, 17.9))) {
            val vex = vex(arena, position)
            vex.noPhysics = true
            check(!BossArenaGeometry.contains(vex.boundingBox))
            BossSummonMaintainer.maintain(arena, boss, setOf(vex.uuid), emptyList())
            check(BossArenaGeometry.contains(vex.boundingBox)) { "Vex remains inside a wall: ${vex.boundingBox}" }
            check(arena.noCollision(vex)) { "Corrected vex still intersects a barrier" }
            vex.discard()
        }
    }

    @GameTest
    fun vexBelowOrIntersectingFloorIsCorrected(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        for (y in listOf(0.8, -2.0)) {
            val vex = vex(arena, Vec3(3.5, y, 3.5))
            vex.noPhysics = true
            vex.deltaMovement = Vec3(0.0, -0.3, 0.0)
            BossSummonMaintainer.maintain(arena, boss, setOf(vex.uuid), emptyList())
            check(vex.boundingBox.minY >= 1.0 && BossArenaGeometry.contains(vex.boundingBox)) { "Vex remains inside or below bedrock" }
            check(arena.noCollision(vex) && vex.deltaMovement == Vec3.ZERO) {
                "Floor correction must remove collision and downward velocity"
            }
            vex.discard()
        }
    }

    @GameTest
    fun largeSummonBoundsIncludeWidthAndHeight(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        for (position in listOf(
            Vec3(-16.0, 2.0, 0.5),
            Vec3(16.5, 2.0, 0.5),
            Vec3(0.5, 2.0, -16.0),
            Vec3(0.5, 2.0, 16.5),
            Vec3(0.5, 24.0, 0.5),
        )) {
            val ghast = requireNotNull(EntityTypes.GHAST.create(arena, EntitySpawnReason.EVENT))
            ghast.setPos(position)
            ghast.addTag(BossSummonSpawner.SUMMON_TAG)
            ghast.setPersistenceRequired()
            ghast.deltaMovement = Vec3(0.2, 0.3, 0.1)
            check(arena.addFreshEntity(ghast))
            check(ghast.bbWidth >= 4.0 && !BossArenaGeometry.contains(ghast.boundingBox))
            BossSummonMaintainer.maintain(arena, boss, setOf(ghast.uuid), emptyList())
            check(BossArenaGeometry.contains(ghast.boundingBox)) { "Large summon still intersects an arena boundary: ${ghast.boundingBox}" }
            check(arena.noCollision(ghast) && ghast.deltaMovement == Vec3.ZERO)
            ghast.discard()
        }
    }

    @GameTest
    fun grossEscapeTeleportsToRing(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val vex = vex(arena, Vec3(8.5, 45.5, 8.5))
        vex.deltaMovement = Vec3(0.0, 0.5, 0.0)
        BossSummonMaintainer.maintain(arena, boss, setOf(vex.uuid), emptyList())
        check(vex.y < 3.0) { "T-C2: gross escape must teleport to ground ring, y=${vex.y}" }
        check((vex.x - 8.0) * (vex.x - 8.0) + (vex.z - 8.0) * (vex.z - 8.0) <= 121.0)
        check(BossArenaGeometry.contains(vex.boundingBox))
        check(vex.deltaMovement == Vec3.ZERO) { "T-C2: teleport must clear velocity" }
    }

    @GameTest
    fun containedSummonUntouched(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val position = Vec3(13.5, 3.0, 13.5)
        val velocity = Vec3(0.15, -0.2, 0.1)
        val vex = vex(arena, position)
        vex.deltaMovement = velocity
        repeat(5) { BossSummonMaintainer.maintain(arena, boss, setOf(vex.uuid), emptyList()) }
        check(vex.position() == position && vex.deltaMovement == velocity) { "T-D: contained summon must remain untouched" }
    }

    @GameTest
    fun wallAdjacentGroundMobUntouched(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        for (x in listOf(-16.69, 17.69)) {
            val position = Vec3(x, 2.0, 8.5)
            val velocity = Vec3(0.2, 0.0, 0.15)
            val zombie = requireNotNull(EntityTypes.ZOMBIE.create(arena, EntitySpawnReason.EVENT))
            zombie.setPos(position)
            zombie.addTag(BossSummonSpawner.SUMMON_TAG)
            zombie.setPersistenceRequired()
            zombie.deltaMovement = velocity
            check(arena.addFreshEntity(zombie))
            repeat(5) { BossSummonMaintainer.maintain(arena, boss, setOf(zombie.uuid), emptyList()) }
            check(zombie.position().distanceToSqr(position) <= 1.0e-12) {
                "Wall-adjacent zombie position changed at x=$x: ${zombie.position()}"
            }
            check(zombie.deltaMovement == velocity) {
                "Wall-adjacent zombie velocity changed at x=$x: expected $velocity, got ${zombie.deltaMovement}"
            }
        }
    }

    @GameTest
    fun tickDrivesMaintain(helper: GameTestHelper) = encounter(helper) { arena, state, _ ->
        player(arena)
        val vex = vex(arena, Vec3(8.5, 45.5, 8.5))
        state.fightActive = true
        state.summonAliveIds = setOf(vex.uuid)
        val clock = arena.server.overworld().levelData as ServerLevelData
        val start = clock.gameTime
        // Calling the controller alone does not advance the world's maintenance clock.
        repeat(12) { offset ->
            clock.setGameTime(start + offset)
            BossFightController.tick(arena.server)
        }
        check(vex.y < 3.0) { "T-E: controller tick must invoke summon maintenance, y=${vex.y}" }
    }
}
