package net.yukulab.colorprogress.boss

import net.yukulab.colorprogress.ModConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BossSummonSpawnerGroupSizeTest {
    @Test
    fun `default phase multiplier reproduces the previous counts for every base count and guardian multiplier`() {
        for (base in 0..60) {
            assertEquals(base, BossSummonSpawner.groupSize(base, 1.0, 1.0))
            for (guardian in listOf(0.5, 0.75, 1.0, 1.25, 1.5)) {
                assertEquals((base * guardian).toInt(), BossSummonSpawner.groupSize(base, guardian, 1.0), "base=$base guardian=$guardian")
            }
        }
    }

    @Test
    fun `default phase multiplier keeps the legacy truncation of floating point products`() {
        // 25 * 1.16 == 28.999999999999996 and 100 * 0.57 == 56.99999999999999 were truncated to 28 and 56 before.
        assertEquals(28, BossSummonSpawner.groupSize(25, 1.16, 1.0))
        assertEquals(56, BossSummonSpawner.groupSize(100, 0.57, 1.0))
        for (base in 0..200) {
            for (guardian in (50..150).map { it / 100.0 }) {
                assertEquals((base * guardian).toInt(), BossSummonSpawner.groupSize(base, guardian, 1.0), "base=$base guardian=$guardian")
            }
        }
    }

    @Test
    fun `phase multiplier scales and rounds down`() {
        assertEquals(8, BossSummonSpawner.groupSize(4, 1.0, 2.0))
        assertEquals(6, BossSummonSpawner.groupSize(4, 1.0, 1.5))
        assertEquals(7, BossSummonSpawner.groupSize(5, 1.0, 1.5))
        assertEquals(2, BossSummonSpawner.groupSize(5, 1.0, 0.5))
        assertEquals(3, BossSummonSpawner.groupSize(4, 1.0, 0.99))
        assertEquals(40, BossSummonSpawner.groupSize(4, 1.0, 10.0))
    }

    @Test
    fun `floating point products do not lose a head`() {
        assertEquals(29, BossSummonSpawner.groupSize(100, 1.0, 0.29))
        assertEquals(7, BossSummonSpawner.groupSize(10, 1.0, 0.7))
        assertEquals(3, BossSummonSpawner.groupSize(10, 1.0, 0.3))
    }

    @Test
    fun `phase multiplier never removes a group that existed but may leave an empty one empty`() {
        assertEquals(1, BossSummonSpawner.groupSize(4, 1.0, 0.1))
        assertEquals(1, BossSummonSpawner.groupSize(1, 1.0, 0.1))
        assertEquals(1, BossSummonSpawner.groupSize(2, 1.0, 0.1))
        // Illusioner with base count 1 is already 0 (1 / 2); guardian 1 * 0.5 is already 0.
        assertEquals(0, BossSummonSpawner.groupSize(0, 1.0, 1.0))
        assertEquals(0, BossSummonSpawner.groupSize(0, 1.0, 0.5))
        assertEquals(0, BossSummonSpawner.groupSize(1, 0.5, 1.0))
        assertEquals(0, BossSummonSpawner.groupSize(1, 0.5, 0.1))
        assertEquals(2, BossSummonSpawner.groupSize(1, 0.5, 4.0))
    }

    @Test
    fun `guardian and phase multipliers both apply`() {
        assertEquals(9, BossSummonSpawner.groupSize(4, 1.5, 1.5))
        assertEquals(2, BossSummonSpawner.groupSize(4, 0.5, 1.0))
        assertEquals(1, BossSummonSpawner.groupSize(4, 0.5, 0.5))
        assertEquals(4, BossSummonSpawner.groupSize(4, 0.5, 2.0))
    }

    @Test
    fun `red phase is unaffected by configuration and every other phase reads its own multiplier`() {
        val multipliers = ModConfig.GontaroBoss.PhaseSummonMultipliers(green = 2.0, orange = 3.0)
        for (phase in BossPhase.entries) {
            val expected = when (phase) {
                BossPhase.GREEN -> 2.0
                BossPhase.ORANGE -> 3.0
                else -> if (phase == BossPhase.RED) 1.0 else 4.0
            }
            assertEquals(expected, multipliers.multiplierFor(phase.dye), "$phase")
        }
        assertEquals(1.0, ModConfig.GontaroBoss.PhaseSummonMultipliers().multiplierFor(BossPhase.RED.dye))
    }
}
