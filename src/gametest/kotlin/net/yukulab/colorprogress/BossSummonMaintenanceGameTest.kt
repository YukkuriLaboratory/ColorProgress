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
import net.minecraft.util.ProblemReporter
import net.minecraft.world.entity.EntityReference
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.animal.bee.Bee
import net.minecraft.world.entity.animal.camel.CamelHusk
import net.minecraft.world.entity.animal.golem.IronGolem
import net.minecraft.world.entity.monster.Silverfish
import net.minecraft.world.entity.monster.Vex
import net.minecraft.world.entity.monster.illager.Pillager
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.storage.ServerLevelData
import net.minecraft.world.level.storage.TagValueInput
import net.minecraft.world.level.storage.TagValueOutput
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.BossSummonMaintainer
import net.yukulab.colorprogress.boss.BossSummonSpawner
import net.yukulab.colorprogress.boss.BossSummonTargeting
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.BossArenaGeometry
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModEntities
import java.util.UUID
import kotlin.math.abs

private typealias EncounterAction = (ServerLevel, BossFightState, GontaroEntity) -> Unit

class BossSummonMaintenanceGameTest {
    private fun encounter(helper: GameTestHelper, action: EncounterAction) = helper.whenBossArenaReady { readyEncounter(helper, action) }

    private fun readyEncounter(helper: GameTestHelper, action: EncounterAction) {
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
            boss.setPos(BossArenaGeometry.CENTER_XZ, 7.0, BossArenaGeometry.CENTER_XZ)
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

    private fun vex(arena: ServerLevel, position: Vec3, id: UUID = UUID.randomUUID()): Vex = Vex(EntityTypes.VEX, arena).also {
        it.uuid = id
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
    fun dismountedJockeysReturnToOriginalSeats(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val summons = BossSummonSpawner.spawn(arena, boss, BossPhase.GRAY)
        val ids = summons.map { it.uuid }.toSet()
        val camel = summons.filterIsInstance<CamelHusk>().first()
        val riders = camel.passengers.toList()
        for (dismounted in listOf(listOf(riders[0]), listOf(riders[1]), riders)) {
            dismounted.forEach { it.stopRiding() }
            BossSummonMaintainer.maintain(arena, boss, ids, emptyList())
            check(camel.passengers == riders && riders.all { it.vehicle === camel }) {
                "Living jockeys must return to the original camel in Husk/Parched seat order"
            }
        }
        camel.ejectPassengers()
        riders.reversed().forEach { check(it.startRiding(camel, true, false)) }
        BossSummonMaintainer.maintain(arena, boss, ids.reversed().toSet(), emptyList())
        check(camel.passengers == riders) { "Incorrect passenger order must be repaired independently of tracked UUID order" }
        val otherCamels = summons.filterIsInstance<CamelHusk>().drop(1)
        check(otherCamels.all { it.passengers.size == 2 }) { "Jockey repair must not steal another camel's riders" }
    }

    @GameTest
    fun jockeyIdentitySurvivesSaveWhileDismounted(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val summons = BossSummonSpawner.spawn(arena, boss, BossPhase.GRAY)
        val ids = summons.map { it.uuid }.toSet()
        val original = summons.filterIsInstance<CamelHusk>().first()
        val riders = original.passengers.toList()
        original.ejectPassengers()
        val saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, arena.registryAccess())
        original.saveWithoutId(saved)
        original.discard()
        val restored = checkNotNull(EntityTypes.CAMEL_HUSK.create(arena, EntitySpawnReason.EVENT))
        restored.load(TagValueInput.create(ProblemReporter.DISCARDING, arena.registryAccess(), saved.buildResult()))
        check(arena.addFreshEntity(restored))
        BossSummonMaintainer.maintain(arena, boss, ids, emptyList())
        check(restored.passengers == riders && riders.all { it.vehicle === restored }) {
            "Saved mount identity must reconnect the existing dismounted riders"
        }
    }

    @GameTest
    fun deadJockeysAndMountsAreNotReplaced(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val summons = BossSummonSpawner.spawn(arena, boss, BossPhase.GRAY)
        val ids = summons.map { it.uuid }.toSet()
        val before = arena.allEntities.map { it.uuid }.toSet()
        val camel = summons.filterIsInstance<CamelHusk>().first()
        val front = camel.passengers[0] as Mob
        val rear = camel.passengers[1] as Mob
        front.stopRiding()
        front.health = 0f
        rear.stopRiding()
        BossSummonMaintainer.maintain(arena, boss, ids, emptyList())
        check(camel.passengers == listOf(rear) && front.vehicle == null && !front.isAlive)
        rear.stopRiding()
        rear.health = 0f
        BossSummonMaintainer.maintain(arena, boss, ids, emptyList())
        check(camel.passengers.isEmpty()) { "Dead riders must never be replaced or remounted" }
        val otherCamel = summons.filterIsInstance<CamelHusk>()[1]
        val livingRiders = otherCamel.passengers.toList()
        otherCamel.ejectPassengers()
        otherCamel.health = 0f
        BossSummonMaintainer.maintain(arena, boss, ids, emptyList())
        check(livingRiders.all { it.vehicle == null }) { "Surviving riders must not mount a dead camel" }
        check(arena.allEntities.map { it.uuid }.toSet() == before) { "Maintenance must never spawn replacements" }
    }

    @GameTest
    fun escapedBeeClampedInside(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val bee = checkNotNull(EntityTypes.BEE.create(arena, EntitySpawnReason.EVENT))
        bee.setPos(20.5, 10.0, 8.5)
        bee.addTag(BossSummonSpawner.SUMMON_TAG)
        check(arena.addFreshEntity(bee))
        bee.deltaMovement = Vec3(0.3, -0.2, 0.1)
        BossSummonMaintainer.maintain(arena, boss, setOf(bee.uuid), emptyList())
        check(BossArenaGeometry.contains(bee.boundingBox)) { "Ordinary flyers must still be clamped inside" }
        check(bee.deltaMovement == Vec3.ZERO) { "Boundary correction must clear escaping momentum" }
    }

    @GameTest
    fun vexPhasingThroughShellKeepsPositionAndChargeVelocity(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        for (position in listOf(
            Vec3(-17.1, 2.0, 8.5),
            Vec3(17.9, 2.0, 8.5),
            Vec3(8.5, 2.0, -17.1),
            Vec3(8.5, 2.0, 17.9),
            Vec3(3.5, 0.8, 3.5),
            Vec3(3.5, 25.0, 3.5),
        )) {
            val vex = vex(arena, position)
            vex.noPhysics = true
            vex.setIsCharging(true)
            val velocity = Vec3(0.15, 0.3, -0.1)
            vex.deltaMovement = velocity
            check(!BossArenaGeometry.contains(vex.boundingBox))
            repeat(5) { BossSummonMaintainer.maintain(arena, boss, setOf(vex.uuid), emptyList()) }
            check(vex.position() == position && vex.deltaMovement == velocity && vex.isCharging) {
                "Minor boundary phasing must preserve the Vex's position and charge velocity at $position"
            }
            vex.discard()
        }
    }

    @GameTest
    fun vexOutsidePlayAreaIsRescued(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        boss.setPos(3.25, 9.0, -4.75)
        for (position in listOf(
            Vec3(3.5, -2.0, 3.5),
            Vec3(3.5, -3.0, 8.5),
            Vec3(20.5, 10.0, 8.5),
            Vec3(-20.5, 5.0, -20.5),
        )) {
            val vex = vex(arena, position)
            vex.noPhysics = true
            vex.setIsCharging(true)
            vex.moveControl.setWantedPosition(position.x * 2, position.y, position.z * 2, 1.0)
            vex.deltaMovement = Vec3(0.15, 0.3, -0.1)
            check(!BossArenaGeometry.contains(vex.boundingBox))
            BossSummonMaintainer.maintain(arena, boss, setOf(vex.uuid), emptyList())
            check(vex.position() == boss.position()) {
                "Vex trapped at $position must return to Gontaro's current position, got ${vex.position()}"
            }
            check(BossArenaGeometry.contains(vex.boundingBox))
            check(!vex.moveControl.hasWanted() && !vex.isCharging) { "Rescue must cancel the old escape destination and charge" }
            check(vex.deltaMovement == Vec3.ZERO) { "Rescue must clear escaping momentum" }
            vex.discard()
        }
    }

    @GameTest
    fun rescuedVexDoesNotResumeEscapingMoveTarget(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val vex = vex(arena, Vec3(20.5, 10.0, 8.5))
        vex.random.setSeed(40L)
        vex.moveControl.setWantedPosition(40.5, 10.0, 8.5, 1.0)
        vex.setIsCharging(true)
        vex.deltaMovement = Vec3(0.5, 0.0, 0.0)
        BossSummonMaintainer.maintain(arena, boss, setOf(vex.uuid), emptyList())
        check(vex.position() == boss.position() && !vex.moveControl.hasWanted() && !vex.isCharging)
        repeat(20) {
            arena.tickNonPassenger(vex)
            check(BossArenaGeometry.contains(vex.boundingBox)) { "A rescued Vex must not immediately escape again" }
            check(vex.position().distanceToSqr(boss.position()) < 25.0) {
                "The stale outside movement goal must not pull the rescued Vex away from Gontaro"
            }
        }
    }

    @GameTest
    fun summonedBeeKeepsStingerAndTarget(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val player = player(arena)
        // Fake players are invulnerable until their client-load timeout drains (ServerPlayer#tick).
        repeat(60) { player.connection.tickClientLoadTimeout() }
        val stinger = checkNotNull(BossSummonSpawner.spawn(arena, boss, BossPhase.YELLOW).filterIsInstance<Bee>().firstOrNull()) {
            "Yellow phase must summon hostile bees"
        }
        BossSummonTargeting.maintainTarget(stinger, listOf(player))
        fun clearHurtCooldownForNextSting() {
            player.damageCooldownTime = 0
            player.setInvulnerableTime(0)
        }
        repeat(2) { sting ->
            clearHurtCooldownForNextSting()
            check(stinger.doHurtTarget(arena, player)) { "Summoned bee must sting the player (sting ${sting + 1})" }
            check(stinger.isAlive && !stinger.hasStung()) {
                "Summoned bee must keep its stinger and survive the sting (sting ${sting + 1})"
            }
            check(stinger.target === player) { "Summoned bee must stay on the player after stinging (sting ${sting + 1})" }
        }
        val wild = checkNotNull(EntityTypes.BEE.create(arena, EntitySpawnReason.EVENT))
        wild.setPos(BossArenaGeometry.CENTER_XZ, 5.0, BossArenaGeometry.CENTER_XZ)
        check(arena.addFreshEntity(wild))
        clearHurtCooldownForNextSting()
        check(wild.doHurtTarget(arena, player)) { "Vanilla sting behavior must be unchanged" }
        check(wild.hasStung()) { "Untagged bee must still lose its stinger" }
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
    fun grossVexEscapeTeleportsToBoss(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        boss.setPos(-3.5, 9.0, 4.25)
        for (position in listOf(
            Vec3(-28.0, 5.0, 0.0),
            Vec3(29.0, 5.0, 0.0),
            Vec3(0.0, 5.0, -28.0),
            Vec3(0.0, 5.0, 29.0),
            Vec3(8.5, 45.5, 8.5),
            Vec3(8.5, -11.0, 8.5),
        )) {
            val vex = vex(arena, position)
            vex.deltaMovement = Vec3(0.0, 0.5, 0.0)
            BossSummonMaintainer.maintain(arena, boss, setOf(vex.uuid), emptyList())
            check(vex.position() == boss.position()) { "Gross Vex escapes must return to Gontaro's current position" }
            check(BossArenaGeometry.contains(vex.boundingBox))
            check(vex.deltaMovement == Vec3.ZERO) { "T-C2: teleport must clear velocity" }
            vex.discard()
        }
    }

    @GameTest
    fun grossEscapesUseDistinctStableSlotsEvenWithUuidHashCollisions(helper: GameTestHelper) = encounter(helper) { arena, _, boss ->
        val sharedBits = UUID.randomUUID().mostSignificantBits
        val escaped = (1..4).map { index ->
            val bits = index.toLong()
            requireNotNull(EntityTypes.GHAST.create(arena, EntitySpawnReason.EVENT)).also {
                it.uuid = UUID(sharedBits, (bits shl 32) or bits)
                it.setPos(0.0, 45.0, 0.0)
                it.addTag(BossSummonSpawner.SUMMON_TAG)
                check(arena.addFreshEntity(it))
            }
        }
        check(escaped.map { it.uuid.hashCode() }.distinct().size == 1) { "Fixture must reproduce UUID hash collisions" }
        val ids = escaped.mapTo(linkedSetOf()) { it.uuid }
        BossSummonMaintainer.maintain(arena, boss, ids, emptyList())
        val positions = escaped.associate { it.uuid to it.position() }
        for ((index, entity) in escaped.withIndex()) {
            check(BossArenaGeometry.contains(entity.boundingBox) && arena.noCollision(entity))
            val dx = entity.x - BossArenaGeometry.CENTER_XZ
            val dz = entity.z - BossArenaGeometry.CENTER_XZ
            check(abs(dx * dx + dz * dz - 100.0) < 0.001 && entity.y < 3.0) {
                "Non-Vex gross escapes must still return to the ground ring"
            }
            for (other in escaped.drop(index + 1)) {
                check(entity.distanceToSqr(other) >= 190.0) { "Escaped summons must occupy separate quadrants" }
            }
        }
        escaped.forEach { it.setPos(0.0, 45.0, 0.0) }
        BossSummonMaintainer.maintain(arena, boss, ids.reversed().toSet(), emptyList())
        check(escaped.all { it.position() == positions[it.uuid] }) { "Rescue slots must not depend on UUID set order" }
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
    fun tickDrivesMaintain(helper: GameTestHelper) = encounter(helper) { arena, state, boss ->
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
        check(vex.position() == boss.position()) { "Controller maintenance must return escaped Vexes to Gontaro" }
    }
}
