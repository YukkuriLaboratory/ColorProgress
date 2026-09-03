package net.yukulab.colorprogress.network.payload

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.yukulab.colorprogress.id

data class ExampleS2CPayload(val message: String, val value: Int) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<out CustomPacketPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<ExampleS2CPayload>(id("example_s2c"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, ExampleS2CPayload> =
            StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8,
                ExampleS2CPayload::message,
                ByteBufCodecs.VAR_INT,
                ExampleS2CPayload::value,
                ::ExampleS2CPayload,
            )
    }
}
