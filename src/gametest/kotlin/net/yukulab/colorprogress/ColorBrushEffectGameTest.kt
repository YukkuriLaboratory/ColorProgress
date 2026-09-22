package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.util.ProblemReporter
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.MoverType
import net.minecraft.world.level.material.PushReaction
import net.minecraft.world.level.storage.TagValueInput
import net.minecraft.world.level.storage.TagValueOutput
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.entity.ColorBrushEffectEntity
import net.yukulab.colorprogress.registry.ModEntities

class ColorBrushEffectGameTest {
    @GameTest
    fun expiresOnExactlyTheTwoHundredthServerTick(helper: GameTestHelper) {
        val effect = create(helper)
        check(effect.getEffectAge() == 0 && !effect.isRemoved) { "A new effect must start alive at age zero" }
        repeat(199) { tick ->
            effect.tick()
            check(effect.getEffectAge() == tick + 1 && !effect.isRemoved) { "Effect expired early at server tick ${tick + 1}" }
        }
        effect.tick()
        check(effect.getEffectAge() == 200 && effect.isRemoved) { "Effect must expire at exactly 200 server ticks" }
        helper.succeed()
    }

    @GameTest
    fun savingAndLoadingPreservesRemainingLifetime(helper: GameTestHelper) {
        for (elapsed in listOf(0, 37, 199)) {
            val original = create(helper)
            repeat(elapsed) { original.tick() }
            val saved = save(original)
            check(saved.getIntOr("Age", -1) == elapsed) { "Saved effect lost its age $elapsed" }
            val loaded = load(helper, saved)
            check(loaded.getEffectAge() == elapsed && loaded.position() == original.position()) { "Reload must preserve age and origin" }
            repeat(199 - elapsed) { loaded.tick() }
            check(!loaded.isRemoved && loaded.getEffectAge() == 199) { "Reloaded effect expired before its remaining lifetime" }
            loaded.tick()
            check(loaded.isRemoved && loaded.getEffectAge() == 200) { "Reloading must not restart the 200-tick lifetime" }
        }
        helper.succeed()
    }

    @GameTest
    fun malformedSavedAgesAreBounded(helper: GameTestHelper) {
        for ((stored, expected) in listOf(Int.MIN_VALUE to 0, -1 to 0, 200 to 200, 201 to 200, Int.MAX_VALUE to 200)) {
            val saved = save(create(helper))
            saved.putInt("Age", stored)
            val loaded = load(helper, saved)
            check(loaded.getEffectAge() == expected) { "Invalid age $stored must load as $expected" }
            loaded.tick()
            check(loaded.isRemoved == (expected == 200)) { "Expired saved effect $stored must be removed on its first tick" }
            check(loaded.getEffectAge() in 0..200) { "Loaded effect age must never overflow" }
        }
        for (saved in listOf(CompoundTag(), CompoundTag().apply { putString("Age", "invalid") })) {
            val loaded = load(helper, saved)
            check(loaded.getEffectAge() == 0) { "Missing or nonnumeric age must start at zero" }
            check(loaded.isNoGravity && loaded.isInvisible && loaded.noPhysics && loaded.isInvulnerable) {
                "Loading incomplete data must preserve visual-anchor flags"
            }
        }
        helper.succeed()
    }

    @GameTest
    fun trackingSnapshotsAndUpdatesContainTheCurrentAge(helper: GameTestHelper) {
        val server = create(helper)
        repeat(73) { server.tick() }
        val replica = create(helper)
        replica.entityData.assignValues(checkNotNull(server.entityData.nonDefaultValues))
        check(replica.getEffectAge() == 73) { "A late tracking client must receive the current age in its initial snapshot" }
        server.entityData.packDirty()
        repeat(3) { tick ->
            server.tick()
            replica.entityData.assignValues(checkNotNull(server.entityData.packDirty()) { "Each server age change must be synchronized" })
            check(replica.getEffectAge() == 74 + tick) { "Tracked replica has stale age ${replica.getEffectAge()}" }
        }
        helper.succeed()
    }

    @GameTest
    fun effectIsStationaryNonPhysicalAndDamageProof(helper: GameTestHelper) {
        val effect = create(helper)
        val origin = effect.position()
        val shulker = checkNotNull(EntityTypes.SHULKER.create(helper.level, EntitySpawnReason.COMMAND))
        check(shulker.canBeCollidedWith(effect)) { "Collision fixture must ordinarily collide" }
        check(effect.isNoGravity && effect.isInvisible && effect.noPhysics && effect.isInvulnerable)
        check(!effect.isPickable && !effect.isPushable && !effect.isPushedByFluid && effect.isIgnoringBlockTriggers)
        check(!effect.canCollideWith(shulker) && !effect.canBeCollidedWith(shulker)) { "Effect must not collide in either direction" }
        check(effect.pistonPushReaction == PushReaction.IGNORE_ENTITY)
        val sources = effect.damageSources()
        for (damage in listOf(sources.generic(), sources.fellOutOfWorld(), sources.genericKill())) {
            check(!effect.hurtServer(helper.level, damage, Float.MAX_VALUE) && !effect.isRemoved) { "Visual effect must ignore $damage" }
        }
        effect.push(Vec3(1.0, 2.0, 3.0))
        check(effect.deltaMovement == Vec3.ZERO) { "External pushes must not accelerate the effect" }
        effect.move(MoverType.PISTON, Vec3(1.0, 0.0, 0.0))
        repeat(10) {
            effect.deltaMovement = Vec3(0.5, -0.5, 0.5)
            effect.tick()
            check(effect.position() == origin && effect.deltaMovement == Vec3.ZERO) { "Effect must remain anchored at its use position" }
        }
        val reloaded = load(helper, save(effect).apply { putBoolean("NoGravity", false) })
        check(reloaded.isNoGravity && reloaded.isInvisible && reloaded.noPhysics && reloaded.isInvulnerable)
        helper.succeed()
    }

    @GameTest
    fun tinyAnchorRemainsTrackableAtArenaViewingDistances(helper: GameTestHelper) {
        val effect = create(helper)
        check(effect.boundingBox.getSize() < 0.11) { "Visual anchor should retain a tiny physical box" }
        for (distance in listOf(16.0, 64.0, 128.0)) {
            val scaled = distance * Entity.getViewScale()
            check(effect.shouldRenderAtSqrDistance(scaled * scaled)) { "Effect was culled at $distance blocks despite its large rays" }
        }
        check(ModEntities.COLOR_BRUSH_EFFECT.clientTrackingRange() == 32 && ModEntities.COLOR_BRUSH_EFFECT.updateInterval() == 1)
        helper.succeed()
    }

    private fun create(helper: GameTestHelper): ColorBrushEffectEntity =
        ColorBrushEffectEntity(ModEntities.COLOR_BRUSH_EFFECT, helper.level).apply {
            setPos(Vec3.atCenterOf(helper.absolutePos(BlockPos(1, 3, 1))))
        }

    private fun save(effect: ColorBrushEffectEntity): CompoundTag {
        val output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, effect.registryAccess())
        effect.saveWithoutId(output)
        return output.buildResult()
    }

    private fun load(helper: GameTestHelper, saved: CompoundTag): ColorBrushEffectEntity = create(helper).apply {
        load(TagValueInput.create(ProblemReporter.DISCARDING, helper.level.registryAccess(), saved))
    }
}
