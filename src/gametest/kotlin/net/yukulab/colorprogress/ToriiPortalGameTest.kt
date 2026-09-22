package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.InsideBlockEffectApplier
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModBlocks

class ToriiPortalGameTest {
    @GameTest
    fun bidirectionalTeleportAndCooldown(helper: GameTestHelper) {
        val overworld = helper.level
        val arena = requireNotNull(overworld.server.getLevel(ModBossDimension.KEY))
        val fight = BossFightState.get(overworld.server)
        val savedEntry = fight.entryPortalPos
        val entry = helper.absolutePos(BlockPos(1, 2, 1))
        val exit = BlockPos(8, 2, 8)
        val savedExitBlock = arena.getBlockState(exit)
        val forcedBefore = arena.forceLoadedChunks.contains(ChunkPos(0, 0).pack())
        arena.setChunkForced(0, 0, true)
        val portal = ModBlocks.TORII_PORTAL.defaultBlockState()
        val pig = helper.spawn(EntityTypes.PIG, BlockPos(1, 2, 1))
        pig.isNoAi = true
        pig.setNoGravity(true)
        val id = pig.uuid
        fun collide(entity: Entity, pos: BlockPos) {
            portal.entityInside(entity.level(), pos, entity, InsideBlockEffectApplier.NOOP, true)
        }
        helper.runAfterDelay(5) {
            try {
                fight.entryPortalPos = null
                overworld.setBlockAndUpdate(entry, portal)
                arena.setBlockAndUpdate(exit, portal)
                collide(pig, entry)
                helper.assertTrue(pig.isRemoved, "teleport must remove source entity")
                helper.assertValueEqual(requireNotNull(fight.entryPortalPos), entry, "teleport must record entry")
                val arrived = requireNotNull(arena.getEntity(id)) { "Entity must arrive in boss arena" }
                helper.assertValueEqual(arrived.position(), Vec3(8.0, 2.0, 8.0), "fixed arena spawn")
                helper.assertTrue(pig.isRemoved, "old entity removed on dimension change")
                helper.assertValueEqual(requireNotNull(fight.entryPortalPos), entry, "first entry recorded")
                collide(arrived, exit)
                helper.assertTrue(arena.getEntity(id) === arrived, "cooldown prevents immediate return")
                arrived.setPortalCooldown(0)
                collide(arrived, exit)
                val returned = requireNotNull(overworld.getEntity(id)) { "Entity must return to overworld" }
                helper.assertValueEqual(returned.position(), Vec3.atBottomCenterOf(entry), "return to entry portal")
                collide(returned, entry)
                helper.assertTrue(overworld.getEntity(id) === returned, "return cooldown prevents loop")
                returned.setPortalCooldown(0)
                collide(returned, entry.east())
                helper.assertValueEqual(requireNotNull(fight.entryPortalPos), entry, "later entries do not overwrite return point")
                val secondArrival = requireNotNull(arena.getEntity(id))
                secondArrival.setPortalCooldown(0)
                fight.entryPortalPos = null
                collide(secondArrival, exit)
                val fallback = requireNotNull(overworld.getEntity(id))
                helper.assertValueEqual(
                    fallback.position(),
                    Vec3.atBottomCenterOf(overworld.respawnData.pos()),
                    "missing entry falls back to world spawn",
                )
            } finally {
                overworld.getEntity(id)?.discard()
                arena.getEntity(id)?.discard()
                arena.setBlockAndUpdate(exit, savedExitBlock)
                // The dimension already owns this ticket; only undo a force added by this fixture.
                arena.setChunkForced(0, 0, forcedBefore)
                fight.entryPortalPos = savedEntry
            }
            helper.assertValueEqual(
                arena.forceLoadedChunks.contains(ChunkPos(0, 0).pack()),
                forcedBefore,
                "Portal cleanup must preserve the arena's existing forced chunk ticket",
            )
            helper.succeed()
        }
    }

    @GameTest
    fun walkingIntoPortalTeleports(helper: GameTestHelper) {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val fight = BossFightState.get(helper.level.server)
        val savedEntry = fight.entryPortalPos
        helper.setBlock(BlockPos(1, 2, 1), ModBlocks.TORII_PORTAL)
        val pig = helper.spawn(EntityTypes.PIG, BlockPos(1, 2, 1))
        pig.isNoAi = true
        pig.setNoGravity(true)
        val id = pig.uuid
        helper.succeedWhen {
            val arrived = arena.getEntity(id)
            helper.assertTrue(arrived != null, "real entity collision must teleport without invoking callback manually")
            helper.assertValueEqual(requireNotNull(arrived).position(), Vec3(8.0, 2.0, 8.0), "actual collision destination")
            arrived.discard()
            fight.entryPortalPos = savedEntry
        }
    }
}
