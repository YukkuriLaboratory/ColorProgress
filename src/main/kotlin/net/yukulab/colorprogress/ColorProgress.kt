package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import me.shedaniel.autoconfig.serializer.Toml4jConfigSerializer
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.command.AltarCommands
import net.yukulab.colorprogress.network.PayloadRegistry
import net.yukulab.colorprogress.registry.ModBlockEntities
import net.yukulab.colorprogress.registry.ModMenus
import net.yukulab.colorprogress.restriction.EventHooks

object ColorProgress : ModInitializer {
    override fun onInitialize() {
        AutoConfig.register(ModConfig::class.java, ::Toml4jConfigSerializer)
        ColorOverrides.load()
        ModBlockEntities.init()
        ModMenus.init()
        PayloadRegistry.registerAll()
        EventHooks.register()
        AltarCommands.register()
        CommonLifecycleEvents.TAGS_LOADED.register { _, _ -> ColorLookup.invalidateCache() }
    }
}
