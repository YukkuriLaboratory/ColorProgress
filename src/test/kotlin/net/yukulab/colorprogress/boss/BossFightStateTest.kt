package net.yukulab.colorprogress.boss

import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtOps
import net.minecraft.server.Bootstrap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.util.UUID

class BossFightStateTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test
    fun `codec round trip preserves every field without storing entity HP`() {
        val state = BossFightState().apply {
            bossContentUnlocked = true
            fightActive = true
            currentPhase = 16
            transitionStage = 2
            transitionStartTick = 1234L
            tntWavesSpawned = 2
            phaseCumulativeDamage = 123.5f
            summonAliveIds = setOf(UUID(1, 2), UUID(3, 4))
            defeatedOnce = true
            entryPortalPos = BlockPos(-123, 64, 789)
            exitPortalPos = BlockPos(30, -40, -50)
        }
        val encoded = BossFightState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow() as CompoundTag
        val decoded = BossFightState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow()
        assertEquals(state.bossContentUnlocked, decoded.bossContentUnlocked)
        assertEquals(state.fightActive, decoded.fightActive)
        assertEquals(state.currentPhase, decoded.currentPhase)
        assertEquals(state.transitionStage, decoded.transitionStage)
        assertEquals(state.transitionStartTick, decoded.transitionStartTick)
        assertEquals(state.tntWavesSpawned, decoded.tntWavesSpawned)
        assertEquals(state.phaseCumulativeDamage, decoded.phaseCumulativeDamage)
        assertEquals(state.summonAliveIds, decoded.summonAliveIds)
        assertEquals(state.defeatedOnce, decoded.defeatedOnce)
        assertEquals(state.entryPortalPos, decoded.entryPortalPos)
        assertEquals(state.exitPortalPos, decoded.exitPortalPos)
        assertEquals(
            setOf(
                "boss_content_unlocked",
                "fight_active",
                "current_phase",
                "transition_stage",
                "transition_start_tick",
                "tnt_waves_spawned",
                "phase_cumulative_damage",
                "summon_alive_ids",
                "defeated_once",
                "entry_portal_pos",
                "exit_portal_pos",
            ),
            encoded.keySet(),
        )
    }

    @Test
    fun `missing fields and null portals retain safe defaults`() {
        val empty = BossFightState.CODEC.parse(NbtOps.INSTANCE, CompoundTag()).getOrThrow()
        val roundTrip = BossFightState.CODEC.parse(
            NbtOps.INSTANCE,
            BossFightState.CODEC.encodeStart(NbtOps.INSTANCE, BossFightState()).getOrThrow(),
        ).getOrThrow()
        listOf(empty, roundTrip).forEach { state ->
            assertFalse(state.bossContentUnlocked)
            assertFalse(state.fightActive)
            assertFalse(state.defeatedOnce)
            assertEquals(1, state.currentPhase)
            assertEquals(0, state.transitionStage)
            assertEquals(0L, state.transitionStartTick)
            assertEquals(0, state.tntWavesSpawned)
            assertEquals(0f, state.phaseCumulativeDamage)
            assertEquals(emptySet<UUID>(), state.summonAliveIds)
            assertNull(state.entryPortalPos)
            assertNull(state.exitPortalPos)
        }
    }

    @Test
    fun `every mutation marks saved data dirty`() {
        val state = BossFightState()
        val mutations: List<() -> Unit> = listOf(
            { state.bossContentUnlocked = true }, { state.fightActive = true },
            { state.transitionStage = 1 }, { state.transitionStartTick = 10L },
            { state.tntWavesSpawned = 1 }, { state.currentPhase = 2 }, { state.phaseCumulativeDamage = 20f },
            { state.summonAliveIds = setOf(UUID(1, 2)) }, { state.defeatedOnce = true },
            { state.entryPortalPos = BlockPos(1, 2, 3) }, { state.exitPortalPos = BlockPos(4, 5, 6) },
            { state.entryPortalPos = null }, { state.exitPortalPos = null },
        )
        mutations.forEach { mutate ->
            state.setDirty(false)
            mutate()
            assertTrue(state.isDirty)
        }
    }

    @Test
    fun `mutable inputs cannot bypass dirty tracking`() {
        val state = BossFightState()
        val ids = mutableSetOf(UUID(1, 2))
        val pos = BlockPos.MutableBlockPos(1, 2, 3)
        state.summonAliveIds = ids
        state.entryPortalPos = pos
        state.exitPortalPos = pos
        ids.clear()
        pos.set(9, 9, 9)
        assertEquals(setOf(UUID(1, 2)), state.summonAliveIds)
        assertEquals(BlockPos(1, 2, 3), state.entryPortalPos)
        assertEquals(BlockPos(1, 2, 3), state.exitPortalPos)
        assertThrows(UnsupportedOperationException::class.java) {
            (state.summonAliveIds as MutableSet<UUID>).clear()
        }
    }

    @Test
    fun `TNT progress bounds are enforced across save and load`() {
        val state = BossFightState()
        listOf(-1, 4).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) { state.tntWavesSpawned = invalid }
            val tag = CompoundTag().apply { putInt("tnt_waves_spawned", invalid) }
            assertTrue(BossFightState.CODEC.parse(NbtOps.INSTANCE, tag).error().isPresent)
        }
        assertEquals(0, state.tntWavesSpawned)
    }

    @Test
    fun `phase bounds are enforced by mutator and codec`() {
        val state = BossFightState()
        listOf(0, 17).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) { state.currentPhase = invalid }
            val tag = CompoundTag().apply { putInt("current_phase", invalid) }
            assertTrue(BossFightState.CODEC.parse(NbtOps.INSTANCE, tag).error().isPresent)
        }
        assertEquals(1, state.currentPhase)
    }
}
