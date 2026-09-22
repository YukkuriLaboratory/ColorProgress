package net.yukulab.colorprogress.network

import io.netty.buffer.Unpooled
import net.minecraft.SharedConstants
import net.minecraft.core.RegistryAccess
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.server.Bootstrap
import net.yukulab.colorprogress.network.payload.BossAppearanceS2CPayload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.util.UUID

class BossAppearancePayloadTest {
    @Test
    fun `wire roundtrip preserves boss identity every phase and removal`() {
        for (phase in 0..16) {
            val buffer = buffer()
            try {
                val payload = BossAppearanceS2CPayload(UUID.randomUUID(), phase)
                BossAppearanceS2CPayload.CODEC.encode(buffer, payload)
                assertEquals(payload, BossAppearanceS2CPayload.CODEC.decode(buffer))
                assertEquals(0, buffer.readableBytes())
            } finally {
                buffer.release()
            }
        }
    }

    @Test
    fun `decode rejects phases outside removal and the sixteen colors`() {
        for (phase in listOf(-1, 17, Int.MAX_VALUE)) {
            val buffer = buffer()
            try {
                buffer.writeUUID(UUID.randomUUID())
                buffer.writeVarInt(phase)
                assertThrows(IllegalArgumentException::class.java) { BossAppearanceS2CPayload.CODEC.decode(buffer) }
            } finally {
                buffer.release()
            }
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
