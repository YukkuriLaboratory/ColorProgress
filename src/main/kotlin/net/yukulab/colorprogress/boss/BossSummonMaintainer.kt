package net.yukulab.colorprogress.boss

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.animal.camel.CamelHusk
import net.minecraft.world.entity.monster.Vex
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.bossdim.BossArenaGeometry
import java.util.UUID

object BossSummonMaintainer {
    const val MAINTENANCE_INTERVAL = 10L

    fun maintain(arena: ServerLevel, boss: GontaroEntity, summonIds: Set<UUID>, players: List<ServerPlayer>) {
        val summons = summonIds.mapNotNull { arena.getEntity(it) as? Mob }.filter { it.isAlive }
        restoreJockeys(summons)
        summons.forEach { BossSummonTargeting.maintainTarget(it, players) }
        val groups = summons.groupBy { BuiltInRegistries.ENTITY_TYPE.getKey(it.type).toString() }.toSortedMap().values
        for ((groupIndex, group) in groups.withIndex()) {
            // Stable slots avoid UUID hash collisions and do not depend on set iteration order.
            for ((index, entity) in group.sortedBy { it.uuid }.withIndex()) {
                if (entity.isPassenger || BossArenaGeometry.contains(entity.boundingBox)) continue
                val grossEscape = entity.x < BossArenaGeometry.PLAYABLE_MIN - 10 || entity.x > BossArenaGeometry.PLAYABLE_MAX + 11 ||
                    entity.z < BossArenaGeometry.PLAYABLE_MIN - 10 || entity.z > BossArenaGeometry.PLAYABLE_MAX + 11 ||
                    entity.y < BossArenaGeometry.FLOOR_Y - 10 || entity.y > 40.0
                // Vexes phase through the arena shell while charging. Rescue only being fully
                // below bedrock or fully beyond the wall shell, so routine maintenance does not
                // erase their movement every ten ticks.
                val belowBedrock = entity.boundingBox.minY < BossArenaGeometry.FLOOR_Y
                val outsideShell = entity.boundingBox.maxX < BossArenaGeometry.WALL_MIN ||
                    entity.boundingBox.minX > BossArenaGeometry.WALL_MAX + 1 ||
                    entity.boundingBox.maxZ < BossArenaGeometry.WALL_MIN ||
                    entity.boundingBox.minZ > BossArenaGeometry.WALL_MAX + 1
                if (entity is Vex) {
                    if (!grossEscape && !belowBedrock && !outsideShell) continue
                    entity.teleportTo(boss.x, boss.y, boss.z)
                    entity.moveControl.setWait()
                    entity.setIsCharging(false)
                    entity.deltaMovement = Vec3.ZERO
                    continue
                }
                if (grossEscape) {
                    val position = BossSummonSpawner.ringPosition(boss, index, group.size, groupIndex, groups.size)
                    entity.teleportTo(position.x, position.y, position.z)
                }
                val corrected = BossArenaGeometry.clampPosition(entity.position(), entity.boundingBox)
                entity.teleportTo(corrected.x, corrected.y, corrected.z)
                entity.deltaMovement = Vec3.ZERO
            }
        }
    }

    private fun restoreJockeys(summons: List<Mob>) {
        val byId = summons.associateBy { it.uuid }
        for (camel in summons.filterIsInstance<CamelHusk>()) {
            val riders = camel.entityTags().mapNotNull { tag ->
                if (!tag.startsWith(BossSummonSpawner.RIDER_TAG_PREFIX)) return@mapNotNull null
                val parts = tag.removePrefix(BossSummonSpawner.RIDER_TAG_PREFIX).split('.', limit = 2)
                val seat = parts.first().toIntOrNull() ?: return@mapNotNull null
                val id = parts.getOrNull(1)?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return@mapNotNull null
                byId[id]?.let { seat to it }
            }.sortedBy { it.first }.map { it.second }
            if (riders.isEmpty() || camel.passengers == riders) continue
            // Reinsert both surviving riders when necessary: mounting only the front rider
            // after a dismount would put the Husk behind the still-mounted Parched.
            riders.forEach { it.stopRiding() }
            for (rider in riders) {
                if (rider.startRiding(camel, true, false)) camel.positionRider(rider)
            }
        }
    }
}
