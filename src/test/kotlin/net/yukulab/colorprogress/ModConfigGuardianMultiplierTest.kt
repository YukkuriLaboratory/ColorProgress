package net.yukulab.colorprogress

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ModConfigGuardianMultiplierTest {
    @Test
    fun `guardian multiplier preserves finite values and clamps the allowed range`() {
        val config = ModConfig()
        for ((value, expected) in listOf(-1.0 to 0.5, 0.5 to 0.5, 0.75 to 0.75, 1.0 to 1.0, 1.5 to 1.5, 2.0 to 1.5)) {
            config.gontaro.guardianSummonMultiplier = value
            assertEquals(expected, config.gontaro.effectiveGuardianSummonMultiplier())
            config.validatePostLoad()
            assertEquals(expected, config.gontaro.guardianSummonMultiplier)
        }
    }

    @Test
    fun `guardian multiplier rejects nonfinite values while keeping other settings intact`() {
        val config = ModConfig()
        config.gontaro.summonCount = 7
        for (value in listOf(Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)) {
            config.gontaro.guardianSummonMultiplier = value
            assertEquals(1.0, config.gontaro.effectiveGuardianSummonMultiplier())
            config.validatePostLoad()
            assertEquals(1.0, config.gontaro.guardianSummonMultiplier)
            assertEquals(7, config.gontaro.summonCount)
        }
    }
}
