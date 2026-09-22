package net.yukulab.colorprogress.boss

import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.item.PrimedTnt
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.bossdim.BossArenaGeometry

/** Falling TNT leaves a different visible opening on each wave. */
object BossTntWaves {
    const val WAVE_COUNT = 3
    const val INTERVAL_TICKS = 120L
    const val FUSE_TICKS = 100
    const val DROP_HEIGHT = 16.0
    private const val CLEAR_RADIUS = 9.0
    private val safeCenters = listOf(Vec3(-9.0, 1.0, -9.0), Vec3(9.0, 1.0, -9.0), Vec3(0.0, 1.0, 9.0))

    fun safeCenter(wave: Int): Vec3 = safeCenters[wave]

    fun positions(wave: Int): List<Vec3> {
        val safe = safeCenter(wave)
        val coordinates = (BossArenaGeometry.PLAYABLE_MIN + 2)..(BossArenaGeometry.PLAYABLE_MAX - 2) step 3
        return coordinates.flatMap { x ->
            coordinates.mapNotNull { z ->
                val dx = x - safe.x
                val dz = z - safe.z
                // TNT's explosion reaches eight blocks; this includes a margin around the refuge.
                if (dx * dx + dz * dz < CLEAR_RADIUS * CLEAR_RADIUS) null else Vec3(x.toDouble(), DROP_HEIGHT, z.toDouble())
            }
        }
    }

    fun spawn(arena: ServerLevel, wave: Int): List<PrimedTnt> = positions(wave).mapNotNull { pos ->
        val tnt = PrimedTnt(EntityTypes.TNT, arena)
        tnt.setPos(pos)
        tnt.deltaMovement = Vec3.ZERO
        tnt.fuse = FUSE_TICKS
        tnt.addTag(BossSummonSpawner.SUMMON_TAG)
        if (arena.addFreshEntity(tnt)) tnt else null
    }
}
