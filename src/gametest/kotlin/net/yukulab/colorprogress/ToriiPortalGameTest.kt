package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.InsideBlockEffectApplier
import net.minecraft.world.entity.Mob
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModBlocks

class ToriiPortalGameTest {
    @GameTest
    fun eastFacingGateRoundTripsThroughItsFrontSide(helper: GameTestHelper) =
        portalFixture(helper, facing = Direction.EAST) { overworld, arena, fight, entry, pig ->
            val exit = ToriiStructure.RETURN_ANCHOR
            collide(pig, entry.above(2))
            check(pig.isRemoved) { "Touching the east-facing gate must teleport into the arena" }
            val arrived = checkNotNull(arena.getEntity(pig.uuid)) { "Entity must arrive in the boss arena" }
            check(arrived.position() == Vec3.atBottomCenterOf(ToriiStructure.frontOf(exit, Direction.EAST))) {
                "East-facing arena arrival must be in front of the return structure"
            }
            arrived.setPortalCooldown(0)
            collide(arrived, exit.south().above(2))
            val returned = checkNotNull(overworld.getEntity(pig.uuid)) { "Entity must return to the overworld" }
            check(returned.position() == Vec3.atBottomCenterOf(ToriiStructure.frontOf(entry, Direction.EAST))) {
                "Return must land in front of the east-facing entry gate"
            }
        }

    @GameTest
    fun bidirectionalTeleportAndCooldown(helper: GameTestHelper) = portalFixture(helper) { overworld, arena, fight, entry, pig ->
        val exit = ToriiStructure.RETURN_ANCHOR
        collide(pig, entry.east().above(2))
        check(pig.isRemoved) { "Teleport must remove the source entity" }
        check(fight.entryPortalPos == entry) { "Touching an upper gate cell must preserve the saved entry anchor" }
        val arrived = checkNotNull(arena.getEntity(pig.uuid)) { "Entity must arrive in the boss arena" }
        check(arrived.position() == Vec3.atBottomCenterOf(exit.north())) { "Arena arrival must be in front of the return structure" }
        collide(arrived, exit)
        check(arena.getEntity(pig.uuid) === arrived) { "Cooldown must prevent immediate return" }
        repeat(99) { arena.tickNonPassenger(arrived) }
        collide(arrived, exit)
        check(arena.getEntity(pig.uuid) === arrived && arrived.isOnPortalCooldown) { "Portal cooldown must last 100 ticks" }
        arena.tickNonPassenger(arrived)
        check(!arrived.isOnPortalCooldown)
        collide(arrived, exit.east().above(2))
        val returned = checkNotNull(overworld.getEntity(pig.uuid)) { "Entity must return to the overworld" }
        check(returned.position() == Vec3.atBottomCenterOf(entry.north())) { "Return must land in front of the saved entry gate" }
        collide(returned, entry)
        check(overworld.getEntity(pig.uuid) === returned) { "Return cooldown must prevent a teleport loop" }
        returned.setPortalCooldown(0)
        collide(returned, entry.above(2))
        check(arena.getEntity(pig.uuid) != null && fight.entryPortalPos == entry) {
            "Later upper-cell entries must not overwrite the anchor"
        }
    }

    @GameTest
    fun walkingIntoPortalTeleports(helper: GameTestHelper) = portalFixture(helper) { overworld, arena, fight, entry, pig ->
        check(pig.position() == Vec3.atBottomCenterOf(entry.north()))
        // NoAI also suppresses LivingEntity.travel in 26.3; remove goals while retaining real movement physics.
        val walker = pig as Mob
        walker.isNoAi = false
        walker.removeFreeWill()
        repeat(12) {
            if (!walker.isRemoved) {
                val before = walker.position()
                walker.deltaMovement = Vec3(0.0, 0.0, 0.2)
                overworld.tickNonPassenger(walker)
                check(walker.isRemoved || walker.z > before.z) {
                    "Walking fixture must advance toward the gate: before=$before, after=${walker.position()}"
                }
            }
        }
        val arrived = checkNotNull(arena.getEntity(pig.uuid)) {
            "Walking through the real structure must teleport through block collision, without invoking entityInside manually"
        }
        check(pig.isRemoved && arrived.position() == Vec3.atBottomCenterOf(ToriiStructure.RETURN_ANCHOR.north()))
        check(arrived.isOnPortalCooldown && fight.entryPortalPos == entry)
    }

    // The fallback teleport lands on the overworld spawn, which is a random test location that is not necessarily
    // loaded; an arrival in a HIDDEN entity section is invisible to getEntity on the same tick. The fixture therefore
    // force-loads and awaits the spawn chunk before the steps run, so the same-tick lookups below are deterministic.
    @GameTest
    fun legacySinglePortalAndMissingEntryKeepTheirReturnDestinations(helper: GameTestHelper) =
        portalFixture(helper, structures = false, awaitSpawnChunk = true) { overworld, arena, fight, entry, pig ->
            check(fight.entryPortalPos == null && !ToriiStructure.hasPortal(overworld, entry))
            collide(pig, entry)
            check(fight.entryPortalPos == entry) { "A successful legacy entry must still record its single-block position" }
            val arrived = checkNotNull(arena.getEntity(pig.uuid)) { "Legacy entry must arrive in the boss arena" }
            check(arrived.position() == Vec3.atBottomCenterOf(ToriiStructure.RETURN_ANCHOR.north()))
            arrived.setPortalCooldown(0)
            collide(arrived, ToriiStructure.RETURN_ANCHOR)
            val returned = checkNotNull(overworld.getEntity(pig.uuid)) { "Legacy return must reach the overworld" }
            check(returned.position() == Vec3.atBottomCenterOf(entry)) { "Legacy single-block portals must keep their old return position" }
            returned.setPortalCooldown(0)
            collide(returned, entry)
            val secondArrival = checkNotNull(arena.getEntity(pig.uuid)) { "Second legacy entry must arrive in the boss arena" }
            secondArrival.setPortalCooldown(0)
            fight.entryPortalPos = null
            collide(secondArrival, ToriiStructure.RETURN_ANCHOR)
            val fallback = checkNotNull(overworld.getEntity(pig.uuid)) { "Fallback must reach the overworld spawn" }
            check(fallback.position() == Vec3.atBottomCenterOf(overworld.respawnData.pos())) {
                "An unregistered entry must still fall back to the overworld spawn"
            }
        }

    private fun collide(entity: Entity, pos: BlockPos) {
        val state = entity.level().getBlockState(pos)
        check(state.`is`(ModBlocks.TORII_PORTAL)) { "Collision fixture must use a real portal block at $pos" }
        state.entityInside(entity.level(), pos, entity, InsideBlockEffectApplier.NOOP, true)
    }

    private fun portalFixture(
        helper: GameTestHelper,
        structures: Boolean = true,
        facing: Direction = Direction.NORTH,
        awaitSpawnChunk: Boolean = false,
        action: (ServerLevel, ServerLevel, BossFightState, BlockPos, Entity) -> Unit,
    ) = helper.whenBossArenaReady(
        overworldChunks = { if (awaitSpawnChunk) listOf(ChunkPos.containing(helper.level.respawnData.pos())) else emptyList() },
    ) {
        val overworld = helper.level
        val arena = checkNotNull(overworld.server.getLevel(ModBossDimension.KEY))
        val fight = BossFightState.get(overworld.server)
        val savedEntry = fight.entryPortalPos
        val entry = helper.absolutePos(BlockPos(4, 2, 2))
        val exit = ToriiStructure.RETURN_ANCHOR
        val entryVolume = ToriiStructure.volumePositions(entry, facing).associateWith(overworld::getBlockState)
        val exitVolume = ToriiStructure.volumePositions(exit, facing).associateWith(arena::getBlockState)
        var pig: Entity? = null
        try {
            // Force the arena center but never unforce: the whole suite shares one arena and tests run
            // concurrently, so an unconditional unload here can evict another test's entities mid-step.
            arena.setChunkForced(0, 0, true)
            if (structures) {
                check(ToriiStructure.place(overworld, entry, facing) && ToriiStructure.place(arena, exit, facing))
                check(ToriiStructure.hasPortal(overworld, entry, facing) && ToriiStructure.hasPortal(arena, exit, facing))
                fight.entryPortalPos = entry
            } else {
                overworld.setBlockAndUpdate(entry, ModBlocks.TORII_PORTAL.defaultBlockState())
                arena.setBlockAndUpdate(exit, ModBlocks.TORII_PORTAL.defaultBlockState())
                fight.entryPortalPos = null
            }
            val spawned = helper.spawn(EntityTypes.PIG, BlockPos(4, 2, 1))
            pig = spawned
            spawned.isNoAi = true
            spawned.setPermanentlyInvulnerable(true)
            spawned.setNoGravity(true)
            spawned.setPos(Vec3.atBottomCenterOf(ToriiStructure.frontOf(entry, facing)))
            action(overworld, arena, fight, entry, spawned)
        } finally {
            pig?.let {
                overworld.getEntity(it.uuid)?.discard()
                arena.getEntity(it.uuid)?.discard()
                if (!it.isRemoved) it.discard()
            }
            entryVolume.forEach { (pos, state) -> overworld.setBlockAndUpdate(pos, state) }
            exitVolume.forEach { (pos, state) -> arena.setBlockAndUpdate(pos, state) }
            fight.entryPortalPos = savedEntry
        }
        check(entryVolume.all { (pos, state) -> overworld.getBlockState(pos) == state })
        check(exitVolume.all { (pos, state) -> arena.getBlockState(pos) == state })
        helper.succeed()
    }
}
