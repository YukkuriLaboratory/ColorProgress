package net.yukulab.colorprogress.network

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.ClientUnlockState
import net.yukulab.colorprogress.ShaderPropertiesHook
import net.yukulab.colorprogress.boss.ClientBossAppearanceState
import net.yukulab.colorprogress.boss.ClientBossState
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.network.payload.BossAppearanceS2CPayload
import net.yukulab.colorprogress.network.payload.BossPhaseS2CPayload
import net.yukulab.colorprogress.network.payload.ColorAssignmentsS2CPayload
import net.yukulab.colorprogress.network.payload.UnlockStateS2CPayload
import org.slf4j.LoggerFactory

object ClientPayloadHandler {
    private val logger = LoggerFactory.getLogger(ClientPayloadHandler::class.java)

    fun registerAll() {
        ClientPlayNetworking.registerGlobalReceiver(BossAppearanceS2CPayload.TYPE) { payload, _ ->
            ClientBossAppearanceState.update(payload)
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> ClientBossAppearanceState.reset() }
        ClientPlayNetworking.registerGlobalReceiver(BossPhaseS2CPayload.TYPE) { payload, _ -> ClientBossState.update(payload) }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> ClientBossState.reset() }
        ClientPlayNetworking.registerGlobalReceiver(ColorAssignmentsS2CPayload.TYPE) { payload, _ ->
            ColorOverrides.applySynced(payload.assignments.associate { (id, ordinal) -> id to DyeColor.entries[ordinal] })
            ShaderPropertiesHook.regenerate()
            logger.debug("Received color assignments: count={}", payload.assignments.size)
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> ColorOverrides.load() }
        ClientPlayNetworking.registerGlobalReceiver(UnlockStateS2CPayload.TYPE) { payload, _ ->
            ClientUnlockState.update(
                payload.unlockedMask,
                payload.counts,
                payload.requiredCounts,
                payload.offered,
                payload.bossUnlocked,
                payload.grayscaleForced,
                payload.offeredNames,
                payload.offeredTints,
            )
            ClientUnlockState.notify(ClientUnlockState.effectiveMask)
            logger.debug(
                "Received unlock state: mask={}, counts={}, required={}",
                payload.unlockedMask,
                payload.counts,
                payload.requiredCounts,
            )
        }
    }
}
