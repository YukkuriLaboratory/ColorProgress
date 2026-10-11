package net.yukulab.colorprogress.boss

import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.entity.AreaEffectCloud
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.ItemSupplier
import net.minecraft.world.entity.projectile.ThrowableProjectile
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import net.yukulab.colorprogress.registry.ModEntities
import java.util.Optional
import java.util.UUID

class GontaroBreathEntity(type: EntityType<out GontaroBreathEntity>, level: Level) :
    ThrowableProjectile(type, level),
    ItemSupplier {
    var phase: BossPhase
        get() = BossPhase.entries[entityData.get(PHASE)]
        set(value) = entityData.set(PHASE, value.ordinal)

    override fun defineSynchedData(builder: SynchedEntityData.Builder) {
        builder.define(PHASE, 0)
    }

    override fun getItem(): ItemStack = ItemStack(
        BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("${phase.dye.getName()}_concrete")),
    )

    override fun getDefaultGravity(): Double = 0.0
    override fun getAirDrag(): Float = 1f

    override fun canHitEntity(entity: Entity): Boolean =
        entity is Player && entity.gameMode() == GameType.SURVIVAL && super.canHitEntity(entity)

    override fun tick() {
        super.tick()
        if (!level().isClientSide && tickCount >= 200) discard()
    }

    override fun onHit(result: HitResult) {
        super.onHit(result)
        if (level() !is ServerLevel || isRemoved) return
        if (phase.breathEffect != null) {
            val cloud = GontaroBreathCloud(ModEntities.GONTARO_BREATH_CLOUD, level())
            cloud.configure(phase)
            val target = (result as? EntityHitResult)?.entity
            val pos = target?.position() ?: result.location
            cloud.setPos(pos)
            cloud.owner = owner as? LivingEntity
            level().addFreshEntity(cloud)
        }
        discard()
    }

    override fun addAdditionalSaveData(output: ValueOutput) {
        super.addAdditionalSaveData(output)
        output.putInt("BreathPhase", phase.ordinal)
        output.putInt("Age", tickCount)
    }

    override fun readAdditionalSaveData(input: ValueInput) {
        super.readAdditionalSaveData(input)
        phase = BossPhase.entries[input.getIntOr("BreathPhase", 0).coerceIn(0, 15)]
        tickCount = input.getIntOr("Age", 0)
    }

    companion object {
        private val PHASE = SynchedEntityData.defineId(GontaroBreathEntity::class.java, EntityDataSerializers.INT)
    }
}

class GontaroBreathCloud(type: EntityType<out GontaroBreathCloud>, level: Level) : AreaEffectCloud(type, level) {
    private var phase = BossPhase.GREEN
    private val nextApplication = mutableMapOf<UUID, Int>()

    fun configure(phase: BossPhase) {
        this.phase = phase
        radius = 4.5f
        duration = 200
        waitTime = 0
        val effect = phase.breathEffect
        val effects = if (effect is BreathEffect.Status) {
            listOf(
                MobEffectInstance(
                    BuiltInRegistries.MOB_EFFECT.get(effect.effectId).orElseThrow(),
                    effect.durationTicks,
                    effect.amplifier,
                ),
            )
        } else {
            emptyList()
        }
        setPotionContents(
            PotionContents(Optional.empty(), Optional.of(phase.dye.textureDiffuseColor and 0xFFFFFF), effects, Optional.empty()),
        )
    }

    override fun tick() {
        val server = level() as? ServerLevel
        if (server == null) {
            super.tick()
            return
        }
        // Vanilla clouds affect all living entities; this cloud must never harm summoned mobs.
        baseTick()
        if (tickCount >= duration) {
            discard()
            return
        }
        if (tickCount % 5 != 0) return
        nextApplication.entries.removeIf { tickCount >= it.value }
        level().getEntitiesOfClass(Player::class.java, boundingBox) {
            it.isAlive && it.gameMode() == GameType.SURVIVAL && it.uuid !in nextApplication &&
                (it.x - x) * (it.x - x) + (it.z - z) * (it.z - z) <= radius * radius
        }.forEach { player ->
            nextApplication[player.uuid] = tickCount + REAPPLICATION_TICKS
            // Bundle the immediate frost damage with the dragon-breath hit so its own
            // invulnerability frames cannot swallow the extra point of freezing damage.
            val frostDamage = if (phase.breathEffect == BreathEffect.Freeze) 1f else 0f
            player.hurtServer(server, player.damageSources().indirectMagic(this, owner), BASE_DAMAGE + frostDamage)
            when (phase.breathEffect) {
                BreathEffect.ClearStatusEffects -> player.removeAllEffects()

                BreathEffect.Ignite -> player.remainingFireTicks = EFFECT_TICKS

                BreathEffect.Freeze ->
                    // Overfill the frozen meter (thaws at 2 ticks/s, damage only needs
                    // full freeze) so the frozen state lingers about twice as long.
                    player.ticksFrozen = player.ticksRequiredToFreeze * 2

                is BreathEffect.Status -> {
                    checkNotNull(get(DataComponents.POTION_CONTENTS)).allEffects.forEach { effect ->
                        // MAGENTA's Instant Damage II is exactly the six-point base hit above.
                        if (!effect.effect.value().isInstantaneous) player.addEffect(MobEffectInstance(effect), this)
                    }
                }

                null -> Unit
            }
        }
    }

    override fun addAdditionalSaveData(output: ValueOutput) {
        super.addAdditionalSaveData(output)
        output.putInt("BreathPhase", phase.ordinal)
    }

    override fun readAdditionalSaveData(input: ValueInput) {
        super.readAdditionalSaveData(input)
        phase = BossPhase.entries[input.getIntOr("BreathPhase", 0).coerceIn(0, 15)]
    }

    companion object {
        const val EFFECT_TICKS = 100
        const val BASE_DAMAGE = 6f
        const val REAPPLICATION_TICKS = 20
    }
}
