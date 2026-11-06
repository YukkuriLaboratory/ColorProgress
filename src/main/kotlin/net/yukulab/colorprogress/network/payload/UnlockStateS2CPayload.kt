package net.yukulab.colorprogress.network.payload

import io.netty.buffer.ByteBuf
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier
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
 * - [grayscaleForced] forces grayscale rendering without changing [unlockedMask].
 *   It is encoded last but one, after [bossUnlocked] and before [offeredNames].
 * - [offeredNames] has exactly 16 entries aligned with the nesting of [offered]; each map keys
 *   an offered item id by string and carries the display name captured at offering time
 *   (e.g. the concrete potion behind a `minecraft:potion` entry).
 * - [offeredTints] has exactly 16 entries aligned with the nesting of [offered]; each map keys an
 *   offered item id by string and carries the potion liquid RGB captured at offering time.
 *   Encoded last.
 */
data class UnlockStateS2CPayload(
    val unlockedMask: Int,
    val counts: List<Int>,
    val requiredCounts: List<Int>,
    val offered: List<List<Identifier>> = List(16) { emptyList() },
    val bossUnlocked: Boolean = false,
    val grayscaleForced: Boolean = false,
    val offeredNames: List<Map<String, Component>> = List(16) { emptyMap() },
    val offeredTints: List<Map<String, Int>> = List(16) { emptyMap() },
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<out CustomPacketPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<UnlockStateS2CPayload>(id("unlock_state"))

        private val COUNTS: StreamCodec<ByteBuf, List<Int>> =
            ByteBufCodecs.list<ByteBuf, Int>().apply(ByteBufCodecs.VAR_INT)

        private val OFFERED: StreamCodec<ByteBuf, List<List<Identifier>>> =
            ByteBufCodecs.list<ByteBuf, List<Identifier>>().apply(
                ByteBufCodecs.list<ByteBuf, Identifier>().apply(Identifier.STREAM_CODEC),
            )

        private val OFFERED_NAMES: StreamCodec<RegistryFriendlyByteBuf, List<Map<String, Component>>> =
            ByteBufCodecs.list<RegistryFriendlyByteBuf, Map<String, Component>>().apply(
                ByteBufCodecs.map({ HashMap<String, Component>() }, ByteBufCodecs.STRING_UTF8, ComponentSerialization.TRUSTED_STREAM_CODEC),
            )

        private val OFFERED_TINTS: StreamCodec<ByteBuf, List<Map<String, Int>>> =
            ByteBufCodecs.list<ByteBuf, Map<String, Int>>().apply(
                ByteBufCodecs.map({ HashMap<String, Int>() }, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.INT),
            )

        val CODEC: StreamCodec<RegistryFriendlyByteBuf, UnlockStateS2CPayload> =
            StreamCodec.composite(
                ByteBufCodecs.VAR_INT,
                UnlockStateS2CPayload::unlockedMask,
                COUNTS,
                UnlockStateS2CPayload::counts,
                COUNTS,
                UnlockStateS2CPayload::requiredCounts,
                OFFERED,
                UnlockStateS2CPayload::offered,
                ByteBufCodecs.BOOL,
                UnlockStateS2CPayload::bossUnlocked,
                ByteBufCodecs.BOOL,
                UnlockStateS2CPayload::grayscaleForced,
                OFFERED_NAMES,
                UnlockStateS2CPayload::offeredNames,
                OFFERED_TINTS,
                UnlockStateS2CPayload::offeredTints,
                { unlockedMask, counts, requiredCounts, offered, bossUnlocked, grayscaleForced, offeredNames, offeredTints ->
                    require(counts.size == 16) { "Unlock state payload must contain exactly 16 counts" }
                    require(requiredCounts.size == 16) { "Unlock state payload must contain exactly 16 required counts" }
                    require(offered.size == 16) { "Unlock state payload must contain exactly 16 offered lists" }
                    require(offeredNames.size == 16) { "Unlock state payload must contain exactly 16 offered name maps" }
                    require(offeredTints.size == 16) { "Unlock state payload must contain exactly 16 offered tint maps" }
                    UnlockStateS2CPayload(
                        unlockedMask,
                        counts,
                        requiredCounts,
                        offered,
                        bossUnlocked,
                        grayscaleForced,
                        offeredNames,
                        offeredTints,
                    )
                },
            )
    }
}
