package net.yukulab.colorprogress.entity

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

class ColorBrushEffectEntity(type: EntityType<out ColorBrushEffectEntity>, level: Level) : Entity(type, level) {
    init {
        configureAnchor()
    }

    fun getEffectAge(): Int = entityData.get(AGE)

    override fun defineSynchedData(builder: SynchedEntityData.Builder) {
        builder.define(AGE, 0)
    }

    override fun tick() {
        // This is a stationary visual anchor, so it needs no base tick's fluid, fire or portal processing.
        deltaMovement = Vec3.ZERO
        if (!level().isClientSide) {
            val age = (getEffectAge() + 1).coerceAtMost(MAX_AGE)
            entityData.set(AGE, age)
            if (age >= MAX_AGE) discard()
        }
    }

    override fun shouldRenderAtSqrDistance(distance: Double): Boolean {
        val renderDistance = 256.0 * getViewScale()
        return distance < renderDistance * renderDistance
    }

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

    override fun addAdditionalSaveData(output: ValueOutput) {
        output.putInt("Age", getEffectAge())
    }

    override fun readAdditionalSaveData(input: ValueInput) {
        entityData.set(AGE, input.getIntOr("Age", 0).coerceIn(0, MAX_AGE))
        configureAnchor()
    }

    private fun configureAnchor() {
        noPhysics = true
        isNoGravity = true
        isInvisible = true
        isPermanentlyInvulnerable = true
        deltaMovement = Vec3.ZERO
    }

    companion object {
        const val MAX_AGE = 200
        private val AGE = SynchedEntityData.defineId(ColorBrushEffectEntity::class.java, EntityDataSerializers.INT)
    }
}
