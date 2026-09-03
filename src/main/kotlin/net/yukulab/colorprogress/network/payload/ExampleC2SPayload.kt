package net.yukulab.colorprogress.network.payload

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.yukulab.colorprogress.id

data class ExampleC2SPayload(val action: String) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<out CustomPacketPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<ExampleC2SPayload>(id("example_c2s"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, ExampleC2SPayload> =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ExampleC2SPayload::action, ::ExampleC2SPayload)
    }
}
