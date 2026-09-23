package net.yukulab.colorprogress.boss

import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EntityReference
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.NeutralMob
import net.minecraft.world.entity.ai.memory.MemoryModuleType
import net.minecraft.world.entity.ai.memory.MemoryStatus
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.bossdim.ModBossDimension

/** Keep goal-based and brain-based summons on the same player-only targeting policy. */
object BossSummonTargeting {
    @JvmStatic
    fun appliesTo(mob: Mob): Boolean = ModBossDimension.isArena(mob.level()) && BossSummonSpawner.SUMMON_TAG in mob.entityTags()

    @JvmStatic
    fun isValidTarget(mob: Mob, target: LivingEntity?): Boolean = target is ServerPlayer && target.isAlive && !target.isRemoved &&
        target.level() === mob.level() && target.gameMode() == GameType.SURVIVAL

    @JvmStatic
    fun maintainTarget(mob: Mob) {
        val level = mob.level() as? ServerLevel ?: return
        maintainTarget(mob, level.players())
    }

    fun maintainTarget(mob: Mob, players: List<ServerPlayer>) {
        if (!appliesTo(mob)) return
        val brain = mob.brain
        val hasAttackMemory = brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)
        val previousBrainTarget = if (hasAttackMemory) brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) else null
        val current = mob.target
        // Retain a valid target instead of constantly switching between nearby players.
        val target = current?.takeIf { isValidTarget(mob, it) && mob.canAttack(it) } as? ServerPlayer
            ?: players.filter { isValidTarget(mob, it) && mob.canAttack(it) }.minByOrNull(mob::distanceToSqr)
        if (mob.targetUnchecked !== target || (hasAttackMemory && previousBrainTarget !== target)) {
            brain.eraseMemory(MemoryModuleType.WALK_TARGET)
            brain.eraseMemory(MemoryModuleType.LOOK_TARGET)
            brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE)
            mob.navigation.stop()
        }
        if (mob.targetUnchecked !== target) mob.target = target
        // Unregistered memories are ignored by Brain.setMemory, so ordinary goal mobs are unchanged.
        brain.setMemory(MemoryModuleType.ATTACK_TARGET, target)
        brain.setMemory(MemoryModuleType.ANGRY_AT, target?.uuid)
        if (mob is NeutralMob) {
            if (target == null) {
                mob.stopBeingAngry()
            } else {
                mob.setPersistentAngerTarget(EntityReference.of(target))
                mob.startPersistentAngerTimer()
            }
        }
    }
}
