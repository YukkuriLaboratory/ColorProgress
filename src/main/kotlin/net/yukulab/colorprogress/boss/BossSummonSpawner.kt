package net.yukulab.colorprogress.boss

import me.shedaniel.autoconfig.AutoConfig
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.ProblemReporter
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.item.PrimedTnt
import net.minecraft.world.entity.monster.illager.Pillager
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.storage.TagValueInput
import net.minecraft.world.level.storage.TagValueOutput
import net.yukulab.colorprogress.ModConfig
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object BossSummonSpawner {
    const val SUMMON_TAG = "colorprogress.boss_summon"

    fun spawn(arena: ServerLevel, boss: GontaroEntity, phase: BossPhase): Set<UUID> {
        val ids = mutableSetOf<UUID>()
        val count = AutoConfig.getConfigHolder(ModConfig::class.java).config.gontaro.summonCount.coerceAtLeast(1)
        val total = if (phase.tntFlood) 16 else phase.summons.size * count
        var index = 0
        fun place(entity: Entity) {
            val angle = 2 * PI * index++ / total
            entity.setPos((boss.x + 10 * cos(angle)).coerceIn(-22.0, 21.0), 2.0, (boss.z + 10 * sin(angle)).coerceIn(-22.0, 21.0))
            entity.addTag(SUMMON_TAG)
            if (entity is Mob) entity.setPersistenceRequired()
            if (arena.addFreshEntity(entity)) ids.add(entity.uuid)
        }
        if (phase.tntFlood) {
            repeat(total) { place(PrimedTnt(EntityTypes.TNT, arena)) }
        } else {
            phase.summons.forEach { spec ->
                repeat(count) {
                    val entity = BuiltInRegistries.ENTITY_TYPE.getValue(spec.entityTypeId).create(arena, EntitySpawnReason.EVENT)
                        ?: error("Cannot create summon ${spec.entityTypeId}")
                    applyFlags(entity, spec.flags, arena)
                    place(entity)
                    spec.flags.jockeyMountId?.let { mountId ->
                        val mount = requireNotNull(BuiltInRegistries.ENTITY_TYPE.getValue(mountId).create(arena, EntitySpawnReason.EVENT))
                        mount.setPos(entity.position())
                        mount.addTag(SUMMON_TAG)
                        if (mount is Mob) mount.setPersistenceRequired()
                        if (arena.addFreshEntity(mount)) {
                            ids.add(mount.uuid)
                            entity.startRiding(mount, true, false)
                        }
                    }
                }
            }
        }
        return ids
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
            if (flags.trident) entity.setItemSlot(EquipmentSlot.MAINHAND, ItemStack(Items.TRIDENT))
            if (entity is Pillager && entity.mainHandItem.isEmpty) entity.setItemSlot(EquipmentSlot.MAINHAND, ItemStack(Items.CROSSBOW))
            if (flags.hostile) entity.target = arena.players().firstOrNull { it.isAlive && it.gameMode() == GameType.SURVIVAL }
        }
    }
}
