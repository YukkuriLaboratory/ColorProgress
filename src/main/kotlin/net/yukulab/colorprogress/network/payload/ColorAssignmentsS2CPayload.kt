package net.yukulab.colorprogress.network.payload

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.id

data class ColorAssignmentsS2CPayload(val assignments: List<Pair<Identifier, Int>>) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<out CustomPacketPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<ColorAssignmentsS2CPayload>(id("color_assignments"))

        private val ENTRY: StreamCodec<RegistryFriendlyByteBuf, Pair<Identifier, Int>> = StreamCodec.composite(
            Identifier.STREAM_CODEC,
            { it.first },
            ByteBufCodecs.VAR_INT,
            { it.second },
            { identifier, ordinal ->
                require(ordinal in DyeColor.entries.indices) { "Invalid dye color ordinal: $ordinal" }
                identifier to ordinal
            },
        )

        val CODEC: StreamCodec<RegistryFriendlyByteBuf, ColorAssignmentsS2CPayload> =
            ByteBufCodecs.list<RegistryFriendlyByteBuf, Pair<Identifier, Int>>().apply(ENTRY)
                .map(::ColorAssignmentsS2CPayload, ColorAssignmentsS2CPayload::assignments)
    }
}
