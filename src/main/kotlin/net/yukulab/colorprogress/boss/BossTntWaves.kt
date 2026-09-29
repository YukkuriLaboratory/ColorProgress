package net.yukulab.colorprogress.boss

import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.item.PrimedTnt
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Explosion
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.bossdim.BossArenaGeometry
import net.yukulab.colorprogress.bossdim.ModBossDimension

/** Falling TNT leaves a different visible opening on each wave. */
object BossTntWaves {
    const val WAVE_COUNT = 3
    const val INTERVAL_TICKS = 120L
    const val FUSE_TICKS = 80
    const val DROP_HEIGHT = 16.0
    private const val CLEAR_RADIUS = 6.0
    private const val REFUGE_RADIUS = 2.0
    private const val WAVE_TAG_PREFIX = "colorprogress.boss_tnt_wave_"
    private val safeCenters = listOf(Vec3(-9.0, 1.0, -9.0), Vec3(9.0, 1.0, -9.0), Vec3(0.0, 1.0, 9.0))

    fun safeCenter(wave: Int): Vec3 = safeCenters[wave]

    /** Only the inner refuge ignores this encounter's own TNT damage and knockback. */
    @JvmStatic
    fun protects(player: Player, explosion: Explosion): Boolean {
        val tnt = explosion.directSourceEntity as? PrimedTnt ?: return false
        if (!ModBossDimension.isArena(player.level()) || tnt.level() !== player.level() ||
            BossSummonSpawner.SUMMON_TAG !in tnt.entityTags()
        ) {
            return false
        }
        val wave = (0 until WAVE_COUNT).firstOrNull { "$WAVE_TAG_PREFIX$it" in tnt.entityTags() } ?: return false
        val center = safeCenter(wave)
        val dx = player.x - center.x
        val dz = player.z - center.z
        return dx * dx + dz * dz <= REFUGE_RADIUS * REFUGE_RADIUS
    }

    fun positions(wave: Int): List<Vec3> {
        val safe = safeCenter(wave)
        val coordinates = (BossArenaGeometry.PLAYABLE_MIN + 2)..(BossArenaGeometry.PLAYABLE_MAX - 2) step 3
        return coordinates.flatMap { x ->
            coordinates.mapNotNull { z ->
                val dx = x - safe.x
                val dz = z - safe.z
                // Leave only a small landing-free opening around the moving refuge.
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
        tnt.addTag("$WAVE_TAG_PREFIX$wave")
        if (arena.addFreshEntity(tnt)) tnt else null
    }
}
