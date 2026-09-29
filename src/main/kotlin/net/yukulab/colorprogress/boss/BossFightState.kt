package net.yukulab.colorprogress.boss

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.BlockPos
import net.minecraft.core.UUIDUtil
import net.minecraft.resources.Identifier
import net.minecraft.server.MinecraftServer
import net.minecraft.util.datafix.DataFixTypes
import net.minecraft.world.level.saveddata.SavedData
import net.minecraft.world.level.saveddata.SavedDataType
import java.util.Collections
import java.util.Optional
import java.util.UUID

class BossFightState private constructor(
    bossContentUnlocked: Boolean,
    fightActive: Boolean,
    currentPhase: Int,
    phaseCumulativeDamage: Float,
    summonAliveIds: Set<UUID>,
    defeatedOnce: Boolean,
    entryPortalPos: Optional<BlockPos>,
    exitPortalPos: Optional<BlockPos>,
    phaseStartTick: Long,
    awaitingReentry: Boolean,
    tntWavesSpawned: Int,
    transitionStartTick: Long,
    transitionStage: Int,
) : SavedData() {
    constructor() : this(false, false, 1, 0f, emptySet(), false, Optional.empty(), Optional.empty(), 0L, false, 0, 0L, 0)

    /** 0 = fighting, 1 = inversion, 2 = sky revealed, 3 = thunder played. */
    var transitionStage: Int = transitionStage
        set(value) {
            require(value in 0..3)
            field = value
            setDirty()
        }

    var transitionStartTick: Long = transitionStartTick
        set(value) {
            field = value
            setDirty()
        }

    var tntWavesSpawned: Int = tntWavesSpawned
        set(value) {
            require(value in 0..BossTntWaves.WAVE_COUNT)
            field = value
            setDirty()
        }

    var awaitingReentry: Boolean = awaitingReentry
        set(value) {
            field = value
            setDirty()
        }

    var phaseStartTick: Long = phaseStartTick
        set(value) {
            field = value
            setDirty()
        }

    var bossContentUnlocked: Boolean = bossContentUnlocked
        set(value) {
            field = value
            setDirty()
        }

    var fightActive: Boolean = fightActive
        set(value) {
            field = value
            setDirty()
        }

    var currentPhase: Int = currentPhase
        set(value) {
            require(value in 1..16) { "Boss phase must be between 1 and 16" }
            field = value
            setDirty()
        }

    var phaseCumulativeDamage: Float = phaseCumulativeDamage
        set(value) {
            field = value
            setDirty()
        }

    var summonAliveIds: Set<UUID> = Collections.unmodifiableSet(summonAliveIds.toSet())
        set(value) {
            field = Collections.unmodifiableSet(value.toSet())
            setDirty()
        }

    var defeatedOnce: Boolean = defeatedOnce
        set(value) {
            field = value
            setDirty()
        }

    var entryPortalPos: BlockPos? = entryPortalPos.orElse(null)?.immutable()
        set(value) {
            field = value?.immutable()
            setDirty()
        }

    var exitPortalPos: BlockPos? = exitPortalPos.orElse(null)?.immutable()
        set(value) {
            field = value?.immutable()
            setDirty()
        }

    companion object {
        val CODEC: Codec<BossFightState> = RecordCodecBuilder.create { instance ->
            instance.group(
                Codec.BOOL.optionalFieldOf("boss_content_unlocked", false).forGetter(BossFightState::bossContentUnlocked),
                Codec.BOOL.optionalFieldOf("fight_active", false).forGetter(BossFightState::fightActive),
                Codec.intRange(1, 16).optionalFieldOf("current_phase", 1).forGetter(BossFightState::currentPhase),
                Codec.FLOAT.optionalFieldOf("phase_cumulative_damage", 0f).forGetter(BossFightState::phaseCumulativeDamage),
                UUIDUtil.CODEC_SET.optionalFieldOf("summon_alive_ids", emptySet()).forGetter(BossFightState::summonAliveIds),
                Codec.BOOL.optionalFieldOf("defeated_once", false).forGetter(BossFightState::defeatedOnce),
                BlockPos.CODEC.optionalFieldOf("entry_portal_pos").forGetter { Optional.ofNullable(it.entryPortalPos) },
                BlockPos.CODEC.optionalFieldOf("exit_portal_pos").forGetter { Optional.ofNullable(it.exitPortalPos) },
                Codec.LONG.optionalFieldOf("phase_start_tick", 0L).forGetter(BossFightState::phaseStartTick),
                Codec.BOOL.optionalFieldOf("awaiting_reentry", false).forGetter(BossFightState::awaitingReentry),
                Codec.intRange(
                    0,
                    BossTntWaves.WAVE_COUNT,
                ).optionalFieldOf("tnt_waves_spawned", 0).forGetter(BossFightState::tntWavesSpawned),
                Codec.LONG.optionalFieldOf("transition_start_tick", 0L).forGetter(BossFightState::transitionStartTick),
                Codec.intRange(0, 3).optionalFieldOf("transition_stage", 0).forGetter(BossFightState::transitionStage),
            ).apply(instance, ::BossFightState)
        }

        val TYPE: SavedDataType<BossFightState> = SavedDataType(
            Identifier.fromNamespaceAndPath("colorprogress", "boss_fight"),
            ::BossFightState,
            CODEC,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE,
        )

        fun get(server: MinecraftServer): BossFightState = server.overworld().dataStorage.computeIfAbsent(TYPE)
    }
}
