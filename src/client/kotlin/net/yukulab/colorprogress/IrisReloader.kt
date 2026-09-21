package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import org.slf4j.LoggerFactory

object IrisReloader {
    private val logger = LoggerFactory.getLogger(IrisReloader::class.java)
    private var requests = 0
    var reloadCount = 0
        private set

    // Client-thread only: coalesced reload queue state; test observation only.
    val isIdle: Boolean
        get() = requests == 0

    fun register() {
        ClientTickEvents.END_CLIENT_TICK.register {
            if (requests > 0) {
                val coalesced = requests
                requests = 0
                try {
                    val apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi")
                    val api = apiClass.getMethod("getInstance").invoke(null)
                    val config = apiClass.getMethod("getConfig").invoke(api)
                    val configClass = Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig")
                    val enabled = configClass.getMethod("areShadersEnabled").invoke(config) as Boolean
                    configClass.getMethod("setShadersEnabledAndApply", java.lang.Boolean.TYPE).invoke(config, enabled)
                    reloadCount++
                    logger.debug("Reloaded Iris shader pack: coalescedRequests={}", coalesced)
                } catch (exception: ReflectiveOperationException) {
                    logger.warn("Unable to reload the Iris shader pack after updating ColorProgress", exception)
                }
            }
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> requests = 0 }
    }

    fun requestReload() {
        if (FabricLoader.getInstance().isModLoaded("iris")) requests++
    }
}
