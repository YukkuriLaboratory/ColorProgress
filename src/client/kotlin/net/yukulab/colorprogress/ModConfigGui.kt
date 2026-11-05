package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfigClient
import me.shedaniel.clothconfig2.gui.entries.DoubleListEntry

internal object ModConfigGui {
    fun register() {
        AutoConfigClient.getGuiRegistry(ModConfig::class.java).registerPredicateTransformer(
            { entries, _, _, _, _, _ ->
                entries.onEach { entry ->
                    (entry as? DoubleListEntry)?.setMinimum(0.5)?.setMaximum(1.5)
                }
            },
            { field -> field.declaringClass == ModConfig.GontaroBoss::class.java && field.name == "guardianSummonMultiplier" },
        )
        AutoConfigClient.getGuiRegistry(ModConfig::class.java).registerPredicateTransformer(
            { entries, _, _, _, _, _ ->
                entries.onEach { entry ->
                    (entry as? DoubleListEntry)?.setMinimum(PHASE_SUMMON_MULTIPLIER_MIN)?.setMaximum(PHASE_SUMMON_MULTIPLIER_MAX)
                }
            },
            { field -> field.declaringClass == ModConfig.GontaroBoss.PhaseSummonMultipliers::class.java },
        )
    }
}
