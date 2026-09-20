package net.yukulab.colorprogress.boss

import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EntityReference
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.NeutralMob
import net.minecraft.world.phys.Vec3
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
                val xDistance = abs(entity.x + 0.5)
                val zDistance = abs(entity.z + 0.5)
                if (xDistance > 34.0 || zDistance > 34.0 || entity.y > 40.0) {
                    val angle = Math.toRadians((abs(id.hashCode().toLong()) % 360).toDouble())
                    entity.teleportTo(
                        (boss.x + 10.0 * cos(angle)).coerceIn(-22.0, 21.0),
                        2.0,
                        (boss.z + 10.0 * sin(angle)).coerceIn(-22.0, 21.0),
                    )
                    entity.deltaMovement = Vec3.ZERO
                } else if (xDistance > 24.5 || zDistance > 24.5 || entity.y > 25.0) {
                    entity.deltaMovement = boss.position().subtract(entity.position()).normalize().scale(0.3)
                }
            }
        }
    }
}
