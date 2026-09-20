package net.yukulab.colorprogress.boss

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.DamageTypeTags
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.registry.ModEntities
import net.yukulab.colorprogress.registry.ModItems

/** SavedData owns the gate and damage budget; entity health is only the total encounter HP. */
object BossFightController {
    fun init() {
        ServerTickEvents.END_SERVER_TICK.register(::tick)
    }

    fun start(server: MinecraftServer) {
        val state = BossFightState.get(server)
        if (!state.bossContentUnlocked || state.fightActive) return
        val arena = server.getLevel(ModBossDimension.KEY) ?: return
        clearSummons(arena, state)
        state.fightActive = true
        state.awaitingReentry = false
        state.currentPhase = 1
        state.phaseCumulativeDamage = 0f
        val boss = boss(arena) ?: newBoss(arena)
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val maxHealth = config.gontaro.maxHealth.coerceAtLeast(1)
        boss.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH)?.baseValue = maxHealth.toDouble()
        boss.health = maxHealth.toFloat()
        enterPhase(arena, state, boss)
    }

    fun tick(server: MinecraftServer) {
        val state = BossFightState.get(server)
        if (state.bossContentUnlocked && !state.defeatedOnce && !state.fightActive) {
            val arena = server.getLevel(ModBossDimension.KEY) ?: return
            if (boss(arena) == null) newBoss(arena)
        }
        if (!state.fightActive) return
        val arena = server.getLevel(ModBossDimension.KEY) ?: return
        val boss = boss(arena) ?: return
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val players = arena.players().filter { it.isAlive && it.gameMode() == GameType.SURVIVAL }
        if (players.isEmpty()) {
            if (state.awaitingReentry) return
            clearSummons(arena, state)
            state.currentPhase = 1
            state.phaseCumulativeDamage = 0f
            state.phaseStartTick = now(server)
            val maxHealth = config.gontaro.maxHealth.coerceAtLeast(1)
            boss.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH)?.baseValue = maxHealth.toDouble()
            boss.health = maxHealth.toFloat()
            boss.setPhase(1)
            state.awaitingReentry = true
            return
        }
        if (state.awaitingReentry) {
            state.awaitingReentry = false
            enterPhase(arena, state, boss)
        }
        prune(arena, state)
        if (now(server) % BossSummonMaintainer.MAINTENANCE_INTERVAL == 0L) {
            BossSummonMaintainer.maintain(arena, boss, state.summonAliveIds, players)
        }
        val elapsed = now(server) - state.phaseStartTick
        if (elapsed >= config.gontaro.forcedPhaseTicks.coerceAtLeast(1)) clearSummons(arena, state)
        boss.setPhase(state.currentPhase)
        if (elapsed > 0 && elapsed % config.gontaro.breathIntervalTicks.coerceAtLeast(1) == 0L) {
            players.forEach(boss::fireBreathAt)
        }
    }

    /** Ranged hits consume at most one phase's budget, never spill into the next gate. */
    fun hurt(boss: GontaroEntity, source: DamageSource, incoming: Float): Boolean {
        val arena = boss.level() as? ServerLevel ?: return false
        val state = BossFightState.get(arena.server)
        if (!state.fightActive || !incoming.isFinite() || incoming <= 0f || !boss.isAlive) return false
        prune(arena, state)
        if (state.summonAliveIds.isNotEmpty() ||
            (!source.`is`(DamageTypeTags.IS_PROJECTILE) && source.isDirect)
        ) {
            return false
        }
        val damage = incoming.coerceAtMost((40f - state.phaseCumulativeDamage).coerceAtLeast(0f))
        if (damage <= 0f) return false
        boss.health = (boss.health - damage).coerceAtLeast(0f)
        state.phaseCumulativeDamage = (state.phaseCumulativeDamage + damage).coerceAtMost(40f)
        if (state.phaseCumulativeDamage >= 40f) {
            if (state.currentPhase == 16) {
                val wasFirstDefeat = !state.defeatedOnce
                state.fightActive = false
                state.defeatedOnce = true
                clearSummons(arena, state)
                if (wasFirstDefeat) rewardFirstVictory(arena, state, boss)
                boss.discard()
            } else {
                state.currentPhase++
                state.phaseCumulativeDamage = 0f
                enterPhase(arena, state, boss)
            }
        }
        return true
    }

    private fun rewardFirstVictory(arena: ServerLevel, state: BossFightState, boss: GontaroEntity) {
        val brush = ItemEntity(arena, boss.x, boss.y, boss.z, ItemStack(ModItems.COLOR_BRUSH), 0.0, 0.0, 0.0)
        brush.setDefaultPickUpDelay()
        arena.addFreshEntity(brush)
        for (y in 2..arena.maxY) {
            val pos = BlockPos(8, y, 8)
            if (arena.getBlockState(pos).canBeReplaced()) {
                if (arena.setBlock(pos, ModBlocks.TORII_PORTAL.defaultBlockState(), 3)) state.exitPortalPos = pos
                return
            }
        }
    }

    private fun enterPhase(arena: ServerLevel, state: BossFightState, boss: GontaroEntity) {
        state.phaseStartTick = now(arena.server)
        boss.setPhase(state.currentPhase)
        state.summonAliveIds = BossSummonSpawner.spawn(arena, boss, BossPhase.entries[state.currentPhase - 1])
    }

    private fun newBoss(arena: ServerLevel): GontaroEntity = GontaroEntity(ModEntities.GONTARO, arena).also {
        it.setPos(8.0, 7.0, 8.0)
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val maxHealth = config.gontaro.maxHealth.coerceAtLeast(1)
        it.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH)?.baseValue = maxHealth.toDouble()
        it.health = maxHealth.toFloat()
        arena.addFreshEntity(it)
    }

    private fun boss(arena: ServerLevel): GontaroEntity? = arena.allEntities.filterIsInstance<GontaroEntity>().firstOrNull { it.isAlive }

    private fun prune(arena: ServerLevel, state: BossFightState) {
        val alive = state.summonAliveIds.filterTo(mutableSetOf()) { id ->
            val entity = arena.getEntity(id)
            entity != null && !entity.isRemoved && (entity !is LivingEntity || entity.isAlive)
        }
        if (alive != state.summonAliveIds) state.summonAliveIds = alive
    }

    private fun clearSummons(arena: ServerLevel, state: BossFightState) {
        state.summonAliveIds.forEach { arena.getEntity(it)?.discard() }
        if (state.summonAliveIds.isNotEmpty()) state.summonAliveIds = emptySet()
    }

    // World game time is monotonic across server restarts, unlike MinecraftServer.tickCount.
    private fun now(server: MinecraftServer): Long = server.overworld().gameTime
}
