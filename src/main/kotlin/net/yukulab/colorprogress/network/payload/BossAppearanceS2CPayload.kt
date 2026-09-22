package net.yukulab.colorprogress.network.payload

import net.minecraft.core.UUIDUtil
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.yukulab.colorprogress.id
import java.util.UUID

/** Appearance follows boss-bar subscriptions, including when the entity is not tracked. Phase zero removes it. */
data class BossAppearanceS2CPayload(val bossId: UUID, val phase: Int) : CustomPacketPayload {
    init {
        require(phase in 0..16) { "Boss appearance phase must be between 0 and 16" }
    }

    override fun type(): CustomPacketPayload.Type<out CustomPacketPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<BossAppearanceS2CPayload>(id("boss_appearance"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, BossAppearanceS2CPayload> = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC,
            BossAppearanceS2CPayload::bossId,
            ByteBufCodecs.VAR_INT,
            BossAppearanceS2CPayload::phase,
            ::BossAppearanceS2CPayload,
        )
    }
}
