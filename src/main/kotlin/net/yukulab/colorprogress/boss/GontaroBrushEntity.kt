package net.yukulab.colorprogress.boss

import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.MoverType
import net.minecraft.world.level.Level
import net.minecraft.world.level.material.PushReaction
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.Vec3
import kotlin.math.cos
import kotlin.math.sin

/**
 * Server-authoritative giant brush orbiting the boss: all players see the same position and color
 * through ordinary entity tracking. Color 0 is the pre-fight rainbow; 1..16 is the boss phase.
 */
class GontaroBrushEntity(type: EntityType<out GontaroBrushEntity>, level: Level) : Entity(type, level) {
    init {
        configureVisual()
    }

    fun getColorState(): Int = entityData.get(COLOR_STATE)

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
        applyOrbitPosition(boss)
        orbitTick++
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

    override fun getInterpolatedBoundingBox(partialTicks: Float) = super.getInterpolatedBoundingBox(partialTicks).inflate(3.0)

    @Deprecated("Deprecated in Java")
    override fun getPickResult() = null

    override fun shouldRenderAtSqrDistance(distance: Double): Boolean = distance < 256.0 * 256.0
    override fun hurtServer(level: ServerLevel, source: DamageSource, damage: Float): Boolean = false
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
        const val ORBIT_PERIOD_TICKS = 400
        private val COLOR_STATE = SynchedEntityData.defineId(GontaroBrushEntity::class.java, EntityDataSerializers.INT)
    }
}
