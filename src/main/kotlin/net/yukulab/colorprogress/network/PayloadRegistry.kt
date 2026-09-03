package net.yukulab.colorprogress.network

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.yukulab.colorprogress.network.payload.ExampleC2SPayload
import net.yukulab.colorprogress.network.payload.ExampleS2CPayload
import org.slf4j.LoggerFactory

object PayloadRegistry {
    private val logger = LoggerFactory.getLogger(PayloadRegistry::class.java)

    fun registerAll() {
        PayloadTypeRegistry.serverboundPlay().register(ExampleC2SPayload.TYPE, ExampleC2SPayload.CODEC)
        PayloadTypeRegistry.clientboundPlay().register(ExampleS2CPayload.TYPE, ExampleS2CPayload.CODEC)
        registerServerHandlers()
        logger.info("Registered network packets")
    }

    private fun registerServerHandlers() {
        ServerPlayNetworking.registerGlobalReceiver(ExampleC2SPayload.TYPE) { payload, context ->
            logger.info("Received C2S action '{}' from {}", payload.action, context.player().name.string)
        }
    }
}
