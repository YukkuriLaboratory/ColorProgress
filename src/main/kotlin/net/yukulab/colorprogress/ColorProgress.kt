package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import me.shedaniel.autoconfig.serializer.Toml4jConfigSerializer
import net.fabricmc.api.ModInitializer
import net.yukulab.colorprogress.altar.StarterAltar
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.command.AltarCommands
import net.yukulab.colorprogress.command.DevelopmentCommands
import net.yukulab.colorprogress.network.PayloadRegistry
import net.yukulab.colorprogress.registry.ModBlockEntities
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.registry.ModCreativeTabs
import net.yukulab.colorprogress.registry.ModEntities
import net.yukulab.colorprogress.registry.ModItems
import net.yukulab.colorprogress.registry.ModMenus
import net.yukulab.colorprogress.restriction.EventHooks
import net.yukulab.colorprogress.restriction.RestrictionHooks

object ColorProgress : ModInitializer {
    override fun onInitialize() {
        AutoConfig.register(ModConfig::class.java, ::Toml4jConfigSerializer)
        ColorOverrides.load()
        ModBossDimension.init()
        // Touch RestrictionHooks so its SERVER_STARTED listener registers before any server starts;
        // lazy first use (from mixins) happens after server startup and misses the event.
        RestrictionHooks.touch()
        ModBlocks.init()
        ModItems.init()
        ModCreativeTabs.init()
        ModBlockEntities.init()
        ModEntities.init()
        ModMenus.init()
        net.yukulab.colorprogress.boss.BossFightController.init()
        PayloadRegistry.registerAll()
        StarterAltar.register()
        EventHooks.register()
        RestrictionHooks.registerLifecycle()
        AltarCommands.register()
        DevelopmentCommands.register()
    }
}
