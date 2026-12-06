package net.yukulab.colorprogress.boss

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.DamageTypeTags
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.monster.cubemob.Slime
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.Projectile
import net.minecraft.world.entity.projectile.arrow.AbstractArrow
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.bossdim.BossArenaGeometry
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.registry.ModEntities
import net.yukulab.colorprogress.registry.ModItems
import java.util.UUID

/** SavedData owns the gate and damage budget; entity health is only the total encounter HP. */
object BossFightController {
    // GH#45: show the inversion cue for a full 2s, then let the recolored world settle before thunder.
    const val SKY_REVEAL_TICKS = 40
    const val THUNDER_TICKS = 118
    const val TRANSITION_TICKS = 120

    // Visibility promotion takes seconds; this generous bound only guards against stale saved UUIDs.
    private const val GRACE_TICKS = 1200L
    private data class TrackedSpawn(val entity: Entity, val spawnTick: Long, val reward: Boolean = false)
    private val tracked = mutableMapOf<UUID, TrackedSpawn>()

    fun init() {
        ServerEntityEvents.ENTITY_LOAD.register { entity, level ->
            // SPLIT_ON_DEATH copies the summon tag but creates fresh UUIDs for each child.
            if (entity is Slime && ModBossDimension.isArena(level) && BossSummonSpawner.SUMMON_TAG in entity.entityTags()) {
                val state = BossFightState.get(level.server)
                if (state.fightActive && !state.awaitingReentry) {
                    tracked[entity.uuid] = TrackedSpawn(entity, now(level.server))
                    if (entity.uuid !in state.summonAliveIds) state.summonAliveIds = state.summonAliveIds + entity.uuid
                }
            }
        }
        ServerTickEvents.END_SERVER_TICK.register(::tick)
        ServerLifecycleEvents.SERVER_STOPPED.register { tracked.clear() }
    }

    fun start(server: MinecraftServer, phase: BossPhase = BossPhase.GREEN, allowReentry: Boolean = false) {
        val state = BossFightState.get(server)
        if (!state.bossContentUnlocked || (state.fightActive && !(allowReentry && state.awaitingReentry))) return
        val arena = server.getLevel(ModBossDimension.KEY) ?: return
        clearSummons(arena, state)
        state.fightActive = true
        state.awaitingReentry = false
        state.currentPhase = phase.number
        state.transitionStage = 0
        state.transitionStartTick = 0L
        state.phaseCumulativeDamage = 0f
        val boss = boss(arena) ?: newBoss(arena)
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val maxHealth = config.gontaro.maxHealth.coerceAtLeast(1)
        boss.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH)?.baseValue = maxHealth.toDouble()
        boss.health = maxHealth.toFloat()
        enterPhase(arena, state, boss)
    }

    /**
     * Returns the encounter to its pre-start state until [start] is issued again.
     * Unlock/defeat flags and portal positions are deliberately left untouched.
     */
    fun stop(server: MinecraftServer): Boolean {
        val state = BossFightState.get(server)
        if (!state.fightActive) return false
        val arena = server.getLevel(ModBossDimension.KEY)
        if (arena != null) clearSummons(arena, state)
        state.summonAliveIds = emptySet()
        state.fightActive = false
        state.awaitingReentry = false
        // Before the first victory the idle phase is 1; afterwards BossPhaseSync publishes the stored phase, which stays BLACK.
        state.currentPhase = if (state.defeatedOnce) BossPhase.BLACK.number else 1
        state.phaseCumulativeDamage = 0f
        state.phaseStartTick = 0L
        state.transitionStage = 0
        state.transitionStartTick = 0L
        state.tntWavesSpawned = 0
        if (arena != null) {
            // Projectiles fired by the boss or its summons, and breath clouds, are not tracked as summons yet would hit
            // anyone who re-enters. Player-owned and pick-up-able arrows (including those of offline players) are left alone.
            arena.allEntities.filter(::clearedByStop).toList().forEach { it.discard() }
            val boss = boss(arena)
            if (state.defeatedOnce) {
                // After the first victory there is no idle boss before a start.
                boss?.discard()
                brush(arena)?.discard()
            } else if (boss != null) {
                val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
                val maxHealth = config.gontaro.maxHealth.coerceAtLeast(1)
                boss.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH)?.baseValue = maxHealth.toDouble()
                boss.health = maxHealth.toFloat()
                boss.setPhase(BossPhase.BLACK.number)
                boss.setBarrierActive(false)
                boss.bossEvent?.removeAllPlayers()
                brush(arena)?.clearBreathInterruption()
            }
        }
        return true
    }

    private fun clearedByStop(entity: Entity): Boolean {
        if (entity is GontaroBreathCloud) return true
        if (entity !is Projectile || entity.owner is Player) return false
        // Mob arrows stay DISALLOWED; only a player owner makes them pickable, even if that owner is offline now.
        return !(entity is AbstractArrow && entity.pickup != AbstractArrow.Pickup.DISALLOWED)
    }

    fun tick(server: MinecraftServer) {
        val state = BossFightState.get(server)
        if (state.bossContentUnlocked && !state.defeatedOnce && !state.fightActive) {
            val arena = server.getLevel(ModBossDimension.KEY) ?: return
            (boss(arena) ?: newBoss(arena)).apply {
                setPhase(BossPhase.BLACK.number)
                setBarrierActive(false)
            }
            ensureBrush(arena)
        }
        if (!state.fightActive) return
        val arena = server.getLevel(ModBossDimension.KEY) ?: return
        val boss = boss(arena) ?: return
        ensureBrush(arena)
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val players = arena.players().filter { it.isAlive && it.gameMode() == GameType.SURVIVAL }
        if (players.isEmpty()) {
            if (state.awaitingReentry) return
            clearSummons(arena, state)
            state.transitionStage = 0
            state.currentPhase = 1
            state.phaseCumulativeDamage = 0f
            state.phaseStartTick = now(server)
            val maxHealth = config.gontaro.maxHealth.coerceAtLeast(1)
            boss.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH)?.baseValue = maxHealth.toDouble()
            boss.health = maxHealth.toFloat()
            boss.setPhase(1)
            state.tntWavesSpawned = 0
            boss.setBarrierActive(false)
            state.awaitingReentry = true
            return
        }
        if (state.awaitingReentry) {
            state.awaitingReentry = false
            enterPhase(arena, state, boss)
        }
        if (state.transitionStage > 0) {
            tickTransition(arena, state, boss)
            return
        }
        prune(arena, state)
        if (now(server) % BossSummonMaintainer.MAINTENANCE_INTERVAL == 0L) {
            BossSummonMaintainer.maintain(arena, boss, state.summonAliveIds, players)
        }
        val elapsed = now(server) - state.phaseStartTick
        if (elapsed >= config.gontaro.forcedPhaseTicks.coerceAtLeast(1)) {
            clearSummons(arena, state)
            // A timeout cancels unspawned waves as well as the current entities.
            if (state.currentPhase == BossPhase.RED.number) state.tntWavesSpawned = BossTntWaves.WAVE_COUNT
        } else if (state.currentPhase == BossPhase.RED.number && state.tntWavesSpawned < BossTntWaves.WAVE_COUNT &&
            state.summonAliveIds.isEmpty() && elapsed >= state.tntWavesSpawned * BossTntWaves.INTERVAL_TICKS
        ) {
            val wave = BossTntWaves.spawn(arena, state.tntWavesSpawned)
            state.summonAliveIds = state.summonAliveIds + wave.map {
                tracked[it.uuid] = TrackedSpawn(it, now(server))
                it.uuid
            }
            state.tntWavesSpawned++
        }
        updateBarrier(arena, state, boss)
        boss.setPhase(state.currentPhase)
        if (elapsed > 0 && elapsed % config.gontaro.breathIntervalTicks.coerceAtLeast(1) == 0L &&
            brush(arena)?.isBreathPaused() != true
        ) {
            players.forEach(boss::fireBreathAt)
        }
    }

    /** Ranged hits consume at most one phase's budget, never spill into the next gate. */
    fun hurt(boss: GontaroEntity, source: DamageSource, incoming: Float): Boolean {
        val arena = boss.level() as? ServerLevel ?: return false
        val state = BossFightState.get(arena.server)
        if (!state.fightActive || !incoming.isFinite() || incoming <= 0f || !boss.isAlive) return false
        // The final TNT is discarded before its explosion damage runs. It must not consume
        // the newly opened damage window or advance its own encounter phase.
        if (source.directEntity?.entityTags()?.contains(BossSummonSpawner.SUMMON_TAG) == true ||
            source.entity?.entityTags()?.contains(BossSummonSpawner.SUMMON_TAG) == true
        ) {
            return false
        }
        prune(arena, state)
        updateBarrier(arena, state, boss)
        if (gateClosed(state) ||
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
                rewardVictory(arena, state, firstVictory = wasFirstDefeat)
                boss.discard()
            } else {
                state.transitionStartTick = now(arena.server)
                state.transitionStage = 1
                boss.setBarrierActive(true)
                playCue(arena, SoundEvents.PORTAL_TRIGGER, 0.8f)
            }
        }
        return true
    }

    /** Every victory leaves a brush; only the first one also opens the return gate, which stays for the rematches. */
    private fun rewardVictory(arena: ServerLevel, state: BossFightState, firstVictory: Boolean) {
        brush(arena)?.discard()
        // Rewards that were picked up or burnt since an earlier victory are no longer worth a reference.
        tracked.entries.removeIf { (_, spawn) -> spawn.reward && spawn.entity.isRemoved }
        // The return gate opens the same way as the entry gate it mirrors; derive that from the live
        // entry structure (fallback NORTH when the entry gate was destroyed or is single-block).
        val entryFacing = state.entryPortalPos?.let { entry ->
            ToriiStructure.findFacing(arena.server.overworld(), entry) ?: Direction.NORTH
        } ?: Direction.NORTH
        // Spec: the brush lands five blocks clear of the central return gate, rotating with it
        // (a north-facing gate drops it five blocks west).
        val drop = Vec3.atBottomCenterOf(ToriiStructure.RETURN_ANCHOR.relative(entryFacing.counterClockWise, 5))
        val brushItem = ItemEntity(arena, drop.x, drop.y, drop.z, ItemStack(ModItems.COLOR_BRUSH), 0.0, 0.0, 0.0)
        brushItem.setDefaultPickUpDelay()
        if (arena.addFreshEntity(brushItem)) tracked[brushItem.uuid] = TrackedSpawn(brushItem, now(arena.server), reward = true)
        if (!firstVictory) return
        val exit = ToriiStructure.RETURN_ANCHOR
        if (ToriiStructure.place(arena, exit, entryFacing)) {
            state.exitPortalPos = exit
        } else {
            // A custom world border or missing template must not strand the victorious players.
            arena.setBlock(exit, ModBlocks.TORII_PORTAL.defaultBlockState(), 3)
            if (arena.getBlockState(exit).`is`(ModBlocks.TORII_PORTAL)) state.exitPortalPos = exit
        }
    }

    private fun tickTransition(arena: ServerLevel, state: BossFightState, boss: GontaroEntity) {
        boss.setBarrierActive(true)
        val elapsed = now(arena.server) - state.transitionStartTick
        if (elapsed >= SKY_REVEAL_TICKS && state.transitionStage == 1) {
            state.currentPhase++
            state.phaseCumulativeDamage = 0f
            boss.setPhase(state.currentPhase)
            state.transitionStage = 2
        }
        if (elapsed >= THUNDER_TICKS && state.transitionStage == 2) {
            playCue(arena, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0f)
            state.transitionStage = 3
        }
        if (elapsed >= TRANSITION_TICKS) enterPhase(arena, state, boss)
    }

    private fun updateBarrier(arena: ServerLevel, state: BossFightState, boss: GontaroEntity) {
        val closed = gateClosed(state)
        if (boss.isBarrierActive() && !closed) playCue(arena, SoundEvents.GLASS_BREAK, 0.7f)
        boss.setBarrierActive(closed)
    }

    /** Every arena listener receives the cue at their own position, even across the arena. */
    private fun playCue(arena: ServerLevel, sound: SoundEvent, pitch: Float) {
        arena.players().forEach { player ->
            player.connection.send(
                ClientboundSoundPacket(
                    BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
                    SoundSource.HOSTILE,
                    player.x,
                    player.y,
                    player.z,
                    1.0f,
                    pitch,
                    arena.random.nextLong(),
                ),
            )
        }
    }

    private fun enterPhase(arena: ServerLevel, state: BossFightState, boss: GontaroEntity) {
        state.transitionStage = 0
        state.phaseStartTick = now(arena.server)
        state.tntWavesSpawned = if (state.currentPhase == BossPhase.RED.number) 1 else 0
        boss.setPhase(state.currentPhase)
        state.summonAliveIds = BossSummonSpawner.spawn(arena, boss, BossPhase.entries[state.currentPhase - 1]).mapTo(mutableSetOf()) {
            tracked[it.uuid] = TrackedSpawn(it, state.phaseStartTick)
            it.uuid
        }
        updateBarrier(arena, state, boss)
    }

    private fun gateClosed(state: BossFightState): Boolean = state.transitionStage > 0 || state.awaitingReentry ||
        state.summonAliveIds.isNotEmpty() ||
        (state.currentPhase == BossPhase.RED.number && state.tntWavesSpawned < BossTntWaves.WAVE_COUNT)

    private fun newBoss(arena: ServerLevel): GontaroEntity = GontaroEntity(ModEntities.GONTARO, arena).also {
        // Floats above the return torii's roof row (entity y up to 7.5 at the arena center).
        it.setPos(BossArenaGeometry.CENTER_XZ, 8.0, BossArenaGeometry.CENTER_XZ)
        it.setPhase(BossPhase.BLACK.number)
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val maxHealth = config.gontaro.maxHealth.coerceAtLeast(1)
        it.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH)?.baseValue = maxHealth.toDouble()
        it.health = maxHealth.toFloat()
        arena.addFreshEntity(it)
    }

    private fun boss(arena: ServerLevel): GontaroEntity? {
        val boss = arena.allEntities.filterIsInstance<GontaroEntity>().firstOrNull { it.isAlive } ?: return null
        // Recenter saved encounters too, while preserving the current hover height.
        if (boss.x != BossArenaGeometry.CENTER_XZ || boss.z != BossArenaGeometry.CENTER_XZ) {
            boss.setPos(BossArenaGeometry.CENTER_XZ, boss.y, BossArenaGeometry.CENTER_XZ)
        }
        return boss
    }

    private fun ensureBrush(arena: ServerLevel) {
        if (brush(arena) != null) return
        val boss = boss(arena) ?: return
        val brush = GontaroBrushEntity(ModEntities.GONTARO_BRUSH, arena)
        brush.setPos(boss.x + GontaroBrushEntity.ORBIT_RADIUS, boss.y + GontaroBrushEntity.HOVER_HEIGHT, boss.z)
        arena.addFreshEntity(brush)
    }

    private fun brush(arena: ServerLevel): GontaroBrushEntity? =
        arena.allEntities.filterIsInstance<GontaroBrushEntity>().firstOrNull { it.isAlive }

    private fun prune(arena: ServerLevel, state: BossFightState) {
        val alive = state.summonAliveIds.filterTo(mutableSetOf()) { id ->
            val spawn = tracked[id]
            val entity = arena.getEntity(id) ?: spawn?.entity
            if (spawn == null && entity != null) tracked[id] = TrackedSpawn(entity, now(arena.server))
            val keep = if (entity == null) {
                now(arena.server) - (spawn?.spawnTick ?: state.phaseStartTick) < GRACE_TICKS
            } else {
                // A large slime is dead for 20 ticks before removal creates its children.
                // Keep its gate entry until that handoff, rather than opening a damage window.
                !entity.isRemoved && (entity !is LivingEntity || entity.isAlive || (entity is Slime && entity.size > 1))
            }
            if (!keep) tracked.remove(id)
            keep
        }
        if (alive != state.summonAliveIds) state.summonAliveIds = alive
    }

    private fun clearSummons(arena: ServerLevel, state: BossFightState) {
        state.summonAliveIds.forEach { id ->
            val entity = arena.getEntity(id) ?: tracked[id]?.entity
            if (entity != null && !entity.isRemoved) {
                // AbstractCubeMob also splits dead parents on DISCARDED. A forced clear must
                // suppress that split, including during the death animation before children exist.
                if (entity is Slime && entity.isDeadOrDying && entity.size > 1) entity.setSize(1, false)
                entity.discard()
            }
            tracked.remove(id)
        }
        if (state.summonAliveIds.isNotEmpty()) state.summonAliveIds = emptySet()
    }

    /** Test encounter cleanup must also reach rewards awaiting chunk visibility. */
    fun discardTrackedRewards(arena: ServerLevel) {
        tracked.entries.removeIf { (_, spawn) ->
            if (spawn.reward && spawn.entity.level() === arena) {
                spawn.entity.discard()
                true
            } else {
                false
            }
        }
    }

    // World game time is monotonic across server restarts, unlike MinecraftServer.tickCount.
    private fun now(server: MinecraftServer): Long = server.overworld().gameTime
}
