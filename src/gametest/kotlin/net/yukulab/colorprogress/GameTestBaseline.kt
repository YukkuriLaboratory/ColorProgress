package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.yukulab.colorprogress.state.ColorProgressState

/**
 * Pins the live (in-memory, never saved) config of the test runs to the values the encounter and offering fixtures are
 * written against: 16 types per color and a summon multiplier of 1.0 for every phase. The release defaults are other
 * numbers (see `ModConfigDefaultsTest`), which only change how many items or summons a scenario needs, not what it
 * checks. Tests of the defaults themselves, and the restrictions, state what they use explicitly.
 *
 * It also settles the starter altar of every world a test creates before its player joins, so that the altar item
 * does not sit in the first hotbar slot of scenarios that look at hands, hotbars or inventories. A test of the
 * handout itself sets [handOutStarterAltar] before it creates its world and then gets the real thing on JOIN.
 */
class GameTestBaseline : ModInitializer {
    override fun onInitialize() {
        // The main mod registers its config in its own initializer; the first server start is late enough in every order.
        ServerLifecycleEvents.SERVER_STARTING.register { pin() }
        ServerLifecycleEvents.SERVER_STARTED.register { server ->
            if (handOutStarterAltar) handOutStarterAltar = false else ColorProgressState.get(server).markStarterAltarGranted()
        }
    }

    private fun pin() {
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        config.requiredTypesPerColor = ModConfig.RequiredTypesPerColor(16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16)
        config.gontaro.phaseSummonMultipliers = ModConfig.GontaroBoss.PhaseSummonMultipliers(
            1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0,
        )
    }

    companion object {
        /** Set before creating a world to leave its starter altar to the real JOIN handler; consumed by that world. */
        @Volatile
        var handOutStarterAltar: Boolean = false
    }
}
