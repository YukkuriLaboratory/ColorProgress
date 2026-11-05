package net.yukulab.colorprogress.boss

import me.shedaniel.autoconfig.AutoConfig
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.ProblemReporter
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.animal.camel.Camel
import net.minecraft.world.entity.monster.cubemob.Slime
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.storage.TagValueInput
import net.minecraft.world.level.storage.TagValueOutput
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.bossdim.BossArenaGeometry
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object BossSummonSpawner {
    const val SUMMON_TAG = "colorprogress.boss_summon"
    internal const val RIDER_TAG_PREFIX = "colorprogress.boss_rider."
    private const val SPAWN_RADIUS = 10.0

    fun spawn(arena: ServerLevel, boss: GontaroEntity, phase: BossPhase): List<Entity> {
        if (phase.tntFlood) return BossTntWaves.spawn(arena, 0)
        val entities = mutableListOf<Entity>()
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config.gontaro
        val count = config.summonCount.coerceAtLeast(1)
        fun createGroup(spec: BossSummon, position: Vec3): Entity {
            val entity = BuiltInRegistries.ENTITY_TYPE.getValue(spec.entityTypeId).create(arena, EntitySpawnReason.EVENT)
                ?: error("Cannot create summon ${spec.entityTypeId}")
            entities.add(entity)
            entity.setPos(position)
            // Retain Camel's spawn/pose initialization; never use Husk's natural jockey lottery.
            if (entity is Camel) {
                entity.finalizeSpawn(arena, arena.getCurrentDifficultyAt(entity.blockPosition()), EntitySpawnReason.EVENT, null)
            }
            applyFlags(entity, spec.flags, arena)
            entity.addTag(SUMMON_TAG)
            if (entity is Mob) entity.setPersistenceRequired()
            // Vanilla uses passenger insertion order for front (Husk) and rear (Parched) seats.
            for ((seat, passenger) in spec.passengers.withIndex()) {
                val rider = createGroup(passenger, position)
                check(rider.startRiding(entity, true, false)) { "Cannot mount ${passenger.entityTypeId} on ${spec.entityTypeId}" }
                // Entity tags persist across saves, including when a rider has dismounted.
                entity.addTag("$RIDER_TAG_PREFIX$seat.${rider.uuid}")
            }
            return entity
        }
        try {
            for ((groupIndex, spec) in phase.summons.withIndex()) {
                val baseCount = count * spec.countMultiplier / spec.countDivisor
                val speciesMultiplier = if (spec.entityTypeId == BuiltInRegistries.ENTITY_TYPE.getKey(EntityTypes.GUARDIAN)) {
                    config.effectiveGuardianSummonMultiplier()
                } else {
                    1.0
                }
                val groupSize = groupSize(baseCount, speciesMultiplier, config.phaseSummonMultipliers.multiplierFor(phase.dye))
                repeat(groupSize) { index ->
                    createGroup(spec, ringPosition(boss, index, groupSize, groupIndex, phase.summons.size))
                }
            }
            entities.forEach { check(arena.addFreshEntity(it)) { "Cannot add summon ${it.type} to arena" } }
            return entities
        } catch (failure: Exception) {
            entities.asReversed().forEach { it.discard() }
            throw failure
        }
    }

    /**
     * Final head count of one summon group: `floor(baseCount * speciesMultiplier * phaseMultiplier)`.
     * The phase multiplier alone never removes a group that existed without it (minimum 1), while the
     * guardian multiplier keeps its documented ability to round a tiny group down to 0.
     * With a phase multiplier of 1.0 the result equals the pre-multiplier behavior.
     */
    internal fun groupSize(baseCount: Int, speciesMultiplier: Double, phaseMultiplier: Double): Int {
        val scaled = baseCount * speciesMultiplier
        val legacySize = scaled.toInt()
        // Leave the pre-existing result untouched (e.g. 25 * 1.16 = 28.999999999999996 -> 28) at the default.
        if (phaseMultiplier == 1.0) return legacySize
        // Only the new phase factor gets the epsilon: it keeps products such as 100 * 0.29 (= 28.999999999999996) from losing a head.
        val phased = (scaled * phaseMultiplier + FLOOR_EPSILON).toInt()
        return if (legacySize >= 1) phased.coerceAtLeast(1) else phased
    }

    private const val FLOOR_EPSILON = 1e-9

    /** Spread each species around the full circle, with an offset between species. */
    internal fun ringPosition(boss: GontaroEntity, index: Int, count: Int, groupIndex: Int, groupCount: Int): Vec3 {
        val angle = 2 * PI * (index + groupIndex.toDouble() / groupCount) / count
        // Shift the whole ring when handling a legacy/off-center boss; clamping individual
        // points collapses several summons onto the same wall-adjacent coordinates.
        val centerX = boss.x.coerceIn(BossArenaGeometry.SPAWN_MIN + SPAWN_RADIUS, BossArenaGeometry.SPAWN_MAX - SPAWN_RADIUS)
        val centerZ = boss.z.coerceIn(BossArenaGeometry.SPAWN_MIN + SPAWN_RADIUS, BossArenaGeometry.SPAWN_MAX - SPAWN_RADIUS)
        return Vec3(centerX + SPAWN_RADIUS * cos(angle), BossArenaGeometry.MIN_ENTITY_Y + 1.0, centerZ + SPAWN_RADIUS * sin(angle))
    }

    fun applyFlags(entity: Entity, flags: SummonFlags, arena: ServerLevel) {
        // Round-trip the complete entity rather than partial load, which resets unspecified fields.
        if (flags.charged || flags.shulkerColor != null) {
            val output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, arena.registryAccess())
            entity.saveWithoutId(output)
            val tag = output.buildResult()
            if (flags.charged) tag.putBoolean("powered", true)
            flags.shulkerColor?.let { tag.putByte("Color", it.id.toByte()) }
            entity.load(TagValueInput.create(ProblemReporter.DISCARDING, arena.registryAccess(), tag))
        }
        if (entity is Mob) {
            BossSummonEquipment.apply(entity)
            if (flags.trident) BossSummonEquipment.equipWeapon(entity, Items.TRIDENT)
            if (flags.ironSpear) BossSummonEquipment.equipWeapon(entity, Items.IRON_SPEAR)
            if (entity is Slime) flags.slimeSize?.let { entity.setSize(it, true) }
            if (flags.hostile) entity.target = arena.players().firstOrNull { it.isAlive && it.gameMode() == GameType.SURVIVAL }
        }
    }
}
