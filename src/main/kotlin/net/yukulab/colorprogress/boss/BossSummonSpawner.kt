package net.yukulab.colorprogress.boss

import me.shedaniel.autoconfig.AutoConfig
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.ProblemReporter
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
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

    fun spawn(arena: ServerLevel, boss: GontaroEntity, phase: BossPhase): List<Entity> {
        if (phase.tntFlood) return BossTntWaves.spawn(arena, 0)
        val entities = mutableListOf<Entity>()
        val count = AutoConfig.getConfigHolder(ModConfig::class.java).config.gontaro.summonCount.coerceAtLeast(1)
        val total = phase.summons.sumOf { it.countMultiplier * count }
        var index = 0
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
            for (passenger in spec.passengers) {
                val rider = createGroup(passenger, position)
                check(rider.startRiding(entity, true, false)) { "Cannot mount ${passenger.entityTypeId} on ${spec.entityTypeId}" }
            }
            return entity
        }
        try {
            for (spec in phase.summons) {
                repeat(count * spec.countMultiplier) {
                    val angle = 2 * PI * index++ / total
                    createGroup(
                        spec,
                        Vec3(
                            BossArenaGeometry.clampSpawnCoordinate(boss.x + 10 * cos(angle)),
                            2.0,
                            BossArenaGeometry.clampSpawnCoordinate(boss.z + 10 * sin(angle)),
                        ),
                    )
                }
            }
            entities.forEach { check(arena.addFreshEntity(it)) { "Cannot add summon ${it.type} to arena" } }
            return entities
        } catch (failure: Exception) {
            entities.asReversed().forEach { it.discard() }
            throw failure
        }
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
            BossSummonEquipment.apply(entity, arena)
            if (flags.trident) BossSummonEquipment.equipWeapon(entity, Items.TRIDENT)
            if (flags.ironSpear) BossSummonEquipment.equipWeapon(entity, Items.IRON_SPEAR)
            if (entity is Slime) flags.slimeSize?.let { entity.setSize(it, true) }
            if (flags.hostile) entity.target = arena.players().firstOrNull { it.isAlive && it.gameMode() == GameType.SURVIVAL }
        }
    }
}
