package net.yukulab.colorprogress.network.payload

import io.netty.buffer.ByteBuf
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.yukulab.colorprogress.id

/**
 * S2C payload carrying the per-world unlock state to clients.
 *
 * Contract (D9, fixed):
 * - Bit i of [unlockedMask] is set when the color with [DyeColor] ordinal i is unlocked
 *   (`1 shl DyeColor.ordinal`; equal to `DyeColor.getId()` for the 16 vanilla colors).
 *   Ordinal was chosen over [DyeColor.getId] to match
 *   [net.yukulab.colorprogress.state.ColorProgressState.unlockedMask].
 * - [counts] has exactly 16 entries; `counts[i]` is the number of distinct offered item
 *   types for the color at ordinal i.
 * - [requiredCounts] has exactly 16 entries; `requiredCounts[i]` is the server-configured
 *   number of distinct item types required to unlock the color at ordinal i.
 */
data class UnlockStateS2CPayload(val unlockedMask: Int, val counts: List<Int>, val requiredCounts: List<Int>) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<out CustomPacketPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<UnlockStateS2CPayload>(id("unlock_state"))

        private val COUNTS: StreamCodec<ByteBuf, List<Int>> =
            ByteBufCodecs.list<ByteBuf, Int>().apply(ByteBufCodecs.VAR_INT)

        val CODEC: StreamCodec<RegistryFriendlyByteBuf, UnlockStateS2CPayload> =
            StreamCodec.composite(
                ByteBufCodecs.VAR_INT,
                UnlockStateS2CPayload::unlockedMask,
                COUNTS,
                UnlockStateS2CPayload::counts,
                COUNTS,
                UnlockStateS2CPayload::requiredCounts,
                { unlockedMask, counts, requiredCounts ->
                    require(counts.size == 16) { "Unlock state payload must contain exactly 16 counts" }
                    require(requiredCounts.size == 16) { "Unlock state payload must contain exactly 16 required counts" }
                    UnlockStateS2CPayload(unlockedMask, counts, requiredCounts)
                },
            )
    }
}
