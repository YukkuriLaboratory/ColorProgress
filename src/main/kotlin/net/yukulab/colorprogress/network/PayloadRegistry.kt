package net.yukulab.colorprogress.network

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.yukulab.colorprogress.network.payload.BossAppearanceS2CPayload
import net.yukulab.colorprogress.network.payload.BossPhaseS2CPayload
import net.yukulab.colorprogress.network.payload.ColorAssignmentsS2CPayload
import net.yukulab.colorprogress.network.payload.UnlockStateS2CPayload
import org.slf4j.LoggerFactory

object PayloadRegistry {
    private val logger = LoggerFactory.getLogger(PayloadRegistry::class.java)

    fun registerAll() {
        PayloadTypeRegistry.clientboundPlay().register(BossAppearanceS2CPayload.TYPE, BossAppearanceS2CPayload.CODEC)
        PayloadTypeRegistry.clientboundPlay().register(BossPhaseS2CPayload.TYPE, BossPhaseS2CPayload.CODEC)
        BossPhaseSync.init()
        PayloadTypeRegistry.clientboundPlay().register(ColorAssignmentsS2CPayload.TYPE, ColorAssignmentsS2CPayload.CODEC)
        PayloadTypeRegistry.clientboundPlay().register(UnlockStateS2CPayload.TYPE, UnlockStateS2CPayload.CODEC)
        UnlockSync.init()
        logger.info("Registered network packets")
    }
}
