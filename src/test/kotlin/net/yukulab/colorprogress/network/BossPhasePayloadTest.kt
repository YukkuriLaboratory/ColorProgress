package net.yukulab.colorprogress.network

import io.netty.buffer.Unpooled
import net.minecraft.SharedConstants
import net.minecraft.core.RegistryAccess
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.server.Bootstrap
import net.yukulab.colorprogress.network.payload.BossPhaseS2CPayload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class BossPhasePayloadTest {
    @Test
    fun `wire roundtrip preserves every phase and fractional health`() {
        for (phase in 1..16) {
            val buffer = buffer()
            try {
                val payload = BossPhaseS2CPayload(phase, 40f - phase * 1.25f, phase)
                BossPhaseS2CPayload.CODEC.encode(buffer, payload)
                assertEquals(payload, BossPhaseS2CPayload.CODEC.decode(buffer))
                assertEquals(0, buffer.readableBytes())
            } finally {
                buffer.release()
            }
        }
    }

    @Test
    fun `decode rejects invalid phase and nonfinite or negative health`() {
        for ((phase, hp) in listOf(0 to 40f, 17 to 40f, 1 to -1f, 1 to Float.NaN, 1 to Float.POSITIVE_INFINITY)) {
            val buffer = buffer()
            try {
                buffer.writeVarInt(phase)
                buffer.writeFloat(hp)
                buffer.writeVarInt(-1)
                assertThrows(IllegalArgumentException::class.java) { BossPhaseS2CPayload.CODEC.decode(buffer) }
            } finally {
                buffer.release()
            }
        }
    }

    @Test
    fun `inactive state decodes with zero health`() {
        val buffer = buffer()
        try {
            buffer.writeVarInt(16)
            buffer.writeFloat(0f)
            buffer.writeVarInt(-1)
            assertEquals(BossPhaseS2CPayload(16, 0f), BossPhaseS2CPayload.CODEC.decode(buffer))
        } finally {
            buffer.release()
        }
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun setup() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }

        private fun buffer() =
            RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY))
    }
}
