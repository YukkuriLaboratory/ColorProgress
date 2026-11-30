package net.yukulab.colorprogress.boss

import me.shedaniel.autoconfig.AutoConfig
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.DamageTypeTags
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.MoverType
import net.minecraft.world.level.Level
import net.minecraft.world.level.material.PushReaction
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.ModConfig
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Server-authoritative giant brush orbiting the boss: all players see the same position and color
 * through ordinary entity tracking. Color 0 is the pre-fight rainbow; 1..16 is the boss phase.
 */
class GontaroBrushEntity(type: EntityType<out GontaroBrushEntity>, level: Level) : Entity(type, level) {
    init {
        configureVisual()
    }

    fun getColorState(): Int = entityData.get(COLOR_STATE)

    /** True during the fixed interruption window. Additional hits do not extend it. */
    fun isBreathPaused(): Boolean = breathPauseTicks > 0

    private var breathPauseTicks = 0
    private var breathStopCooldownTicks = 0

    fun clearBreathInterruption() {
        breathPauseTicks = 0
        breathStopCooldownTicks = 0
    }

    private fun setColorState(color: Int) {
        if (entityData.get(COLOR_STATE) != color) entityData.set(COLOR_STATE, color)
    }

    override fun defineSynchedData(builder: SynchedEntityData.Builder) {
        builder.define(COLOR_STATE, 0)
    }

    override fun tick() {
        if (level().isClientSide) return
        val server = level() as ServerLevel
        val boss = server.allEntities.filterIsInstance<GontaroEntity>().firstOrNull { it.isAlive }
        if (boss == null) {
            discard()
            return
        }
        setColorState(if (BossFightState.get(server.server).fightActive) boss.getSyncedPhase() else 0)
        if (isBreathPaused()) {
            // Freeze both the orbit and bobbing as shared visual feedback without changing shader colors.
            breathPauseTicks--
            if (breathPauseTicks == 0) {
                breathStopCooldownTicks = AutoConfig.getConfigHolder(ModConfig::class.java).config.gontaro
                    .breathStopCooldownTicks.coerceAtLeast(0)
            }
        } else {
            applyOrbitPosition(boss)
            orbitTick++
            if (breathStopCooldownTicks > 0) breathStopCooldownTicks--
        }
        deltaMovement = Vec3.ZERO
    }

    /** Advances the orbit by one tick's worth of arc. */
    fun applyOrbitPosition(boss: GontaroEntity) {
        val angle = orbitTick * (Math.PI * 2 / ORBIT_PERIOD_TICKS)
        setPos(
            boss.x + cos(angle) * ORBIT_RADIUS,
            boss.y + HOVER_HEIGHT + sin(orbitTick / 20.0) * BOB_AMPLITUDE,
            boss.z + sin(angle) * ORBIT_RADIUS,
        )
    }

    /** Server-side only; the client interpolates the synced position. */
    fun orbitTicks(): Int = orbitTick

    private var orbitTick = 0

    override fun isAlwaysTicking(): Boolean = true

    // Projectile collision uses this box, not the expanded render-culling box below.
    // Enclose the camera-facing square at any yaw or pitch so visible brush pixels can be shot.
    override fun makeBoundingBox(position: Vec3): AABB = AABB(
        position.x - HITBOX_HORIZONTAL_RADIUS,
        position.y + SPRITE_VERTICAL_OFFSET - SPRITE_SIZE / 2.0,
        position.z - HITBOX_HORIZONTAL_RADIUS,
        position.x + HITBOX_HORIZONTAL_RADIUS,
        position.y + SPRITE_VERTICAL_OFFSET + SPRITE_SIZE / 2.0,
        position.z + HITBOX_HORIZONTAL_RADIUS,
    )

    override fun getInterpolatedBoundingBox(partialTicks: Float) = super.getInterpolatedBoundingBox(partialTicks).inflate(3.0)

    @Deprecated("Deprecated in Java")
    override fun getPickResult() = null

    override fun shouldRenderAtSqrDistance(distance: Double): Boolean = distance < 256.0 * 256.0

    // Projectiles must reach the server-side brush so a player shot is one shared decision for the whole room.
    override fun canBeHitByProjectile(): Boolean {
        val server = (level() as? ServerLevel)?.server ?: return false
        return isAlive && BossFightState.get(server).fightActive
    }

    override fun hurtServer(level: ServerLevel, source: DamageSource, damage: Float): Boolean {
        val server = level.server
        if (!source.`is`(DamageTypeTags.IS_PROJECTILE) || !BossFightState.get(server).fightActive) return false
        val hitY = y + SPRITE_VERTICAL_OFFSET
        // Even a hit during the pause/cooldown must be recognizable to the shooter and nearby players.
        level.playSound(null, x, hitY, z, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, 2.0f, 1.4f)
        level.sendParticles(ParticleTypes.CRIT, true, true, x, hitY, z, 16, 0.35, 0.35, 0.35, 0.15)
        if (!isBreathPaused() && breathStopCooldownTicks == 0) {
            breathPauseTicks = AutoConfig.getConfigHolder(ModConfig::class.java).config.gontaro.breathStopTicks.coerceAtLeast(1)
        }
        return true
    }
    override fun canBeCollidedWith(other: Entity?): Boolean = false
    override fun canCollideWith(other: Entity): Boolean = false
    override fun isPickable(): Boolean = false
    override fun isPushable(): Boolean = false
    override fun isPushedByFluid(): Boolean = false
    override fun isIgnoringBlockTriggers(): Boolean = true
    override fun getPistonPushReaction(): PushReaction = PushReaction.IGNORE_ENTITY
    override fun move(moverType: MoverType, delta: Vec3) = Unit
    override fun push(x: Double, y: Double, z: Double) = Unit

    override fun addAdditionalSaveData(output: ValueOutput) = Unit

    override fun readAdditionalSaveData(input: ValueInput) {
        configureVisual()
    }

    private fun configureVisual() {
        noPhysics = true
        isNoGravity = true
        isInvisible = true
        isPermanentlyInvulnerable = true
        deltaMovement = Vec3.ZERO
    }

    override fun shouldBeSaved(): Boolean = false

    companion object {
        const val ORBIT_RADIUS = 4.5
        const val HOVER_HEIGHT = 3.5
        const val BOB_AMPLITUDE = 0.7
        const val ORBIT_PERIOD_TICKS = 200
        const val SPRITE_SIZE = 2.5
        const val SPRITE_VERTICAL_OFFSET = -HOVER_HEIGHT * 0.25
        private val HITBOX_HORIZONTAL_RADIUS = SPRITE_SIZE / 2.0 * sqrt(2.0)
        private val COLOR_STATE = SynchedEntityData.defineId(GontaroBrushEntity::class.java, EntityDataSerializers.INT)
    }
}
