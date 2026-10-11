package net.yukulab.colorprogress.network.payload

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.id

/** hp is remaining phase health; transitionTicks is -1 outside the phase transition. */
data class BossPhaseS2CPayload(val phase: Int, val hp: Float, val transitionTicks: Int = -1) : CustomPacketPayload {
    init {
        require(phase in 1..16)
        require(transitionTicks in -1..BossFightController.TRANSITION_TICKS)
        require(hp.isFinite() && hp >= 0f)
    }

    override fun type(): CustomPacketPayload.Type<out CustomPacketPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<BossPhaseS2CPayload>(id("boss_phase"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, BossPhaseS2CPayload> = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            BossPhaseS2CPayload::phase,
            ByteBufCodecs.FLOAT,
            BossPhaseS2CPayload::hp,
            ByteBufCodecs.VAR_INT,
            BossPhaseS2CPayload::transitionTicks,
            ::BossPhaseS2CPayload,
        )
    }
}
