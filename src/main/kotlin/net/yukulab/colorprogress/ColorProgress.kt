package net.yukulab.colorprogress

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import me.shedaniel.autoconfig.AutoConfig
import me.shedaniel.autoconfig.serializer.Toml4jConfigSerializer
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.yukulab.colorprogress.altar.SpawnAltarPlacer
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.command.AltarCommands
import net.yukulab.colorprogress.network.PayloadRegistry
import net.yukulab.colorprogress.registry.ModBlockEntities
import net.yukulab.colorprogress.registry.ModMenus
import net.yukulab.colorprogress.restriction.EventHooks
import org.slf4j.LoggerFactory

object ColorProgress : ModInitializer {
    private val logger = LoggerFactory.getLogger(MOD_ID)
    private val job = SupervisorJob()
    val modDispatcher = Dispatchers.Default + job
    lateinit var serverDispatcher: CoroutineDispatcher
        private set

    override fun onInitialize() {
        AutoConfig.register(ModConfig::class.java, ::Toml4jConfigSerializer)
        ModBlockEntities.init()
        ModMenus.init()
        PayloadRegistry.registerAll()
        EventHooks.register()
        AltarCommands.register()
        SpawnAltarPlacer.register()
        CommonLifecycleEvents.TAGS_LOADED.register { _, _ -> ColorLookup.invalidateCache() }
        initCoroutines()
        logger.info("Hello Fabric world!")
    }

    private fun initCoroutines() {
        ServerLifecycleEvents.SERVER_STARTED.register { server ->
            serverDispatcher = server.asCoroutineDispatcher()
        }
        ServerLifecycleEvents.SERVER_STOPPED.register {
            runBlocking {
                job.cancelAndJoin()
            }
        }
    }
}
