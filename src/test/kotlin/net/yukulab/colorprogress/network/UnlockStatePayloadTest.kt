package net.yukulab.colorprogress.network

import io.netty.buffer.Unpooled
import net.minecraft.SharedConstants
import net.minecraft.core.RegistryAccess
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.yukulab.colorprogress.network.payload.UnlockStateS2CPayload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class UnlockStatePayloadTest {
    @Test
    fun `boss unlock boolean is appended and roundtrips both states`() {
        val flagStates = listOf(false, true).flatMap { boss -> listOf(false, true).map { forced -> boss to forced } }
        for ((bossUnlocked, grayscaleForced) in flagStates) {
            val buf = buffer()
            val encoded = buffer()
            try {
                buf.writeVarInt(5)
                repeat(2) {
                    buf.writeVarInt(16)
                    repeat(16) { index -> buf.writeVarInt(index) }
                }
                buf.writeVarInt(16)
                repeat(16) { buf.writeVarInt(0) }
                buf.writeBoolean(bossUnlocked)
                buf.writeBoolean(grayscaleForced)
                buf.writeVarInt(16)
                repeat(16) { buf.writeVarInt(0) }
                buf.writeVarInt(16)
                repeat(16) { buf.writeVarInt(0) }
                val decoded = UnlockStateS2CPayload.CODEC.decode(buf)
                assertEquals(bossUnlocked, decoded.bossUnlocked)
                assertEquals(grayscaleForced, decoded.grayscaleForced)
                assertEquals(0, buf.readableBytes(), "The appended boss gate and grayscale flag must be consumed")
                assertEquals(5, decoded.unlockedMask)
                assertEquals((0..15).toList(), decoded.counts)
                assertEquals((0..15).toList(), decoded.requiredCounts)
                assertEquals(List(16) { emptyList<Identifier>() }, decoded.offered)
                UnlockStateS2CPayload.CODEC.encode(encoded, decoded)
                encoded.readVarInt()
                repeat(2) {
                    assertEquals(16, encoded.readVarInt())
                    repeat(16) { index -> assertEquals(index, encoded.readVarInt()) }
                }
                assertEquals(16, encoded.readVarInt())
                repeat(16) { assertEquals(0, encoded.readVarInt()) }
                assertEquals(bossUnlocked, encoded.readBoolean())
                assertEquals(grayscaleForced, encoded.readBoolean())
                assertEquals(16, encoded.readVarInt())
                repeat(16) { assertEquals(0, encoded.readVarInt()) }
                assertEquals(16, encoded.readVarInt())
                repeat(16) { assertEquals(0, encoded.readVarInt()) }
                assertEquals(0, encoded.readableBytes())
            } finally {
                buf.release()
                encoded.release()
            }
        }
    }

    @Test
    fun `roundtrip preserves offered color and item order`() {
        val offered = List(16) { color ->
            listOf(Identifier.parse("test:color_${color}_second"), Identifier.parse("test:color_${color}_first"))
        }
        val payload = UnlockStateS2CPayload(5, List(16) { 2 }, List(16) { 16 }, offered)
        assertEquals(payload, roundtrip(payload))
        assertEquals(offered, roundtrip(payload).offered)
    }

    @Test
    fun `roundtrip preserves offered potion display names`() {
        val names = List(16) { color ->
            if (color == 3) {
                mapOf("minecraft:potion" to Component.translatable("item.minecraft.potion.effect.healing"))
            } else {
                emptyMap()
            }
        }
        val payload = UnlockStateS2CPayload(5, List(16) { 2 }, List(16) { 16 }, offeredNames = names)
        assertEquals(names, roundtrip(payload).offeredNames)
    }

    @Test
    fun `roundtrip preserves offered potion tints`() {
        val tints = List(16) { color ->
            if (color == 3) {
                mapOf("minecraft:potion" to 0xF82423, "minecraft:splash_potion" to -13083194)
            } else {
                emptyMap()
            }
        }
        val payload = UnlockStateS2CPayload(5, List(16) { 2 }, List(16) { 16 }, offeredTints = tints)
        assertEquals(tints, roundtrip(payload).offeredTints)
    }

    @Test
    fun `decode rejects offered tints without exactly sixteen maps`() {
        for (size in listOf(0, 15, 17)) {
            val buf = buffer()
            try {
                buf.writeVarInt(0)
                repeat(2) {
                    buf.writeVarInt(16)
                    repeat(16) { buf.writeVarInt(0) }
                }
                buf.writeVarInt(16)
                repeat(16) { buf.writeVarInt(0) }
                buf.writeBoolean(false)
                buf.writeBoolean(false)
                buf.writeVarInt(16)
                repeat(16) { buf.writeVarInt(0) }
                buf.writeVarInt(size)
                repeat(size) { buf.writeVarInt(0) }
                val error = assertThrows(IllegalArgumentException::class.java) {
                    UnlockStateS2CPayload.CODEC.decode(buf)
                }
                assertEquals("Unlock state payload must contain exactly 16 offered tint maps", error.message)
            } finally {
                buf.release()
            }
        }
    }

    @Test
    fun `decode rejects offered names without exactly sixteen maps`() {
        for (size in listOf(0, 15, 17)) {
            val buf = buffer()
            try {
                buf.writeVarInt(0)
                repeat(2) {
                    buf.writeVarInt(16)
                    repeat(16) { buf.writeVarInt(0) }
                }
                buf.writeVarInt(16)
                repeat(16) { buf.writeVarInt(0) }
                buf.writeBoolean(false)
                buf.writeBoolean(false)
                buf.writeVarInt(size)
                repeat(size) { buf.writeVarInt(0) }
                buf.writeVarInt(16)
                repeat(16) { buf.writeVarInt(0) }
                val error = assertThrows(IllegalArgumentException::class.java) {
                    UnlockStateS2CPayload.CODEC.decode(buf)
                }
                assertEquals("Unlock state payload must contain exactly 16 offered name maps", error.message)
            } finally {
                buf.release()
            }
        }
    }

    @Test
    fun `decode rejects offered without exactly sixteen color lists`() {
        for (size in listOf(0, 15, 17)) {
            val buf = buffer()
            try {
                buf.writeVarInt(0)
                repeat(2) {
                    buf.writeVarInt(16)
                    repeat(16) { buf.writeVarInt(0) }
                }
                buf.writeVarInt(size)
                repeat(size) { buf.writeVarInt(0) }
                buf.writeBoolean(false)
                buf.writeBoolean(false)
                buf.writeVarInt(16)
                repeat(16) { buf.writeVarInt(0) }
                buf.writeVarInt(16)
                repeat(16) { buf.writeVarInt(0) }
                val error = assertThrows(IllegalArgumentException::class.java) {
                    UnlockStateS2CPayload.CODEC.decode(buf)
                }
                assertEquals("Unlock state payload must contain exactly 16 offered lists", error.message)
            } finally {
                buf.release()
            }
        }
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }

        // The codec only reads plain varints, so an empty registry access is sufficient here.
        private fun buffer(): RegistryFriendlyByteBuf = RegistryFriendlyByteBuf(
            Unpooled.buffer(),
            RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY),
        )

        private fun roundtrip(payload: UnlockStateS2CPayload): UnlockStateS2CPayload {
            val buf = buffer()
            UnlockStateS2CPayload.CODEC.encode(buf, payload)
            return UnlockStateS2CPayload.CODEC.decode(buf)
        }
    }

    @Test
    fun `roundtrip preserves a normal payload`() {
        val payload = UnlockStateS2CPayload(
            unlockedMask = 0b0000_0010_0100_1001,
            counts = List(16) { 3 },
            requiredCounts = List(16) { 16 },
        )
        assertEquals(payload, roundtrip(payload))
    }

    @Test
    fun `roundtrip preserves empty state`() {
        val payload = UnlockStateS2CPayload(
            unlockedMask = 0,
            counts = List(16) { 0 },
            requiredCounts = List(16) { 16 },
        )
        assertEquals(payload, roundtrip(payload))
    }

    @Test
    fun `decode rejects counts without exactly sixteen entries`() {
        val buf = buffer()
        UnlockStateS2CPayload.CODEC.encode(
            buf,
            UnlockStateS2CPayload(unlockedMask = 0, counts = List(15) { 0 }, requiredCounts = List(16) { 16 }),
        )

        assertThrows(IllegalArgumentException::class.java) {
            UnlockStateS2CPayload.CODEC.decode(buf)
        }
    }

    @Test
    fun `decode rejects required counts without exactly sixteen entries`() {
        val buf = buffer()
        UnlockStateS2CPayload.CODEC.encode(
            buf,
            UnlockStateS2CPayload(unlockedMask = 0, counts = List(16) { 0 }, requiredCounts = List(15) { 16 }),
        )

        assertThrows(IllegalArgumentException::class.java) {
            UnlockStateS2CPayload.CODEC.decode(buf)
        }
    }

    @Test
    fun `roundtrip preserves full 0xFFFF mask`() {
        val payload = UnlockStateS2CPayload(
            unlockedMask = 0xFFFF,
            counts = List(16) { 9 },
            requiredCounts = List(16) { 16 },
        )
        assertEquals(payload, roundtrip(payload))
    }

    @Test
    fun `roundtrip preserves counts 0 to 15`() {
        val payload = UnlockStateS2CPayload(
            unlockedMask = 1,
            counts = (0..15).toList(),
            requiredCounts = List(16) { 16 },
        )
        val decoded = roundtrip(payload)
        assertEquals((0..15).toList(), decoded.counts)
        assertEquals(16, decoded.counts.size)
        assertEquals(List(16) { 16 }, decoded.requiredCounts)
    }

    @Test
    fun `roundtrip preserves mixed counts with empty and multi-byte varint values`() {
        val mixed = listOf(0, 42, 0, 7, 999, 128, 0, 3, 16, 0, 5, 12345, 2, 0, 64, 1)
        val payload = UnlockStateS2CPayload(
            unlockedMask = 0b1010_0101_0101_1010,
            counts = mixed,
            requiredCounts = List(16) { it + 1 },
        )
        assertEquals(payload, roundtrip(payload))
    }
}
