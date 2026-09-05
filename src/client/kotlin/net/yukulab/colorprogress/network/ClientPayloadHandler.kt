package net.yukulab.colorprogress.network

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.yukulab.colorprogress.ClientUnlockState
import net.yukulab.colorprogress.network.payload.UnlockStateS2CPayload
import org.slf4j.LoggerFactory

object ClientPayloadHandler {
    private val logger = LoggerFactory.getLogger(ClientPayloadHandler::class.java)

    fun registerAll() {
        ClientPlayNetworking.registerGlobalReceiver(UnlockStateS2CPayload.TYPE) { payload, _ ->
            ClientUnlockState.update(payload.unlockedMask, payload.counts, payload.requiredCounts)
            ClientUnlockState.notify(payload.unlockedMask)
            logger.debug(
                "Received unlock state: mask={}, counts={}, required={}",
                payload.unlockedMask,
                payload.counts,
                payload.requiredCounts,
            )
        }
    }
}
