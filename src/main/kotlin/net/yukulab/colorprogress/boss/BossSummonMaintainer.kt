package net.yukulab.colorprogress.boss

import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EntityReference
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.NeutralMob
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.bossdim.BossArenaGeometry
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object BossSummonMaintainer {
    const val MAINTENANCE_INTERVAL = 10L

    fun maintain(arena: ServerLevel, boss: GontaroEntity, summonIds: Set<UUID>, players: List<ServerPlayer>) {
        for (id in summonIds) {
            val entity = arena.getEntity(id)
            if (entity is Mob) {
                val nearest = players.minByOrNull { entity.distanceToSqr(it) } ?: continue
                entity.target = nearest
                if (entity is NeutralMob) {
                    entity.setPersistentAngerTarget(EntityReference.of(nearest))
                    entity.startPersistentAngerTimer()
                }
            }
        }
        for (id in summonIds) {
            val entity = arena.getEntity(id)
            if (entity is Mob) {
                if (BossArenaGeometry.contains(entity.boundingBox)) continue
                val grossEscape = entity.x < BossArenaGeometry.PLAYABLE_MIN - 10 || entity.x > BossArenaGeometry.PLAYABLE_MAX + 11 ||
                    entity.z < BossArenaGeometry.PLAYABLE_MIN - 10 || entity.z > BossArenaGeometry.PLAYABLE_MAX + 11 ||
                    entity.y < BossArenaGeometry.FLOOR_Y - 10 || entity.y > 40.0
                if (grossEscape) {
                    val angle = Math.toRadians((abs(id.hashCode().toLong()) % 360).toDouble())
                    entity.teleportTo(
                        BossArenaGeometry.clampSpawnCoordinate(boss.x + 10.0 * cos(angle)),
                        2.0,
                        BossArenaGeometry.clampSpawnCoordinate(boss.z + 10.0 * sin(angle)),
                    )
                }
                val corrected = BossArenaGeometry.clampPosition(entity.position(), entity.boundingBox)
                entity.teleportTo(corrected.x, corrected.y, corrected.z)
                entity.deltaMovement = Vec3.ZERO
            }
        }
    }
}
