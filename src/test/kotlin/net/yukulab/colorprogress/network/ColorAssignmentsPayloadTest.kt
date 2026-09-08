package net.yukulab.colorprogress.network

import io.netty.buffer.Unpooled
import net.minecraft.SharedConstants
import net.minecraft.core.RegistryAccess
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.yukulab.colorprogress.MOD_ID
import net.yukulab.colorprogress.network.payload.ColorAssignmentsS2CPayload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class ColorAssignmentsPayloadTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }

        private fun buffer(): RegistryFriendlyByteBuf = RegistryFriendlyByteBuf(
            Unpooled.buffer(),
            RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY),
        )

        private fun roundtrip(payload: ColorAssignmentsS2CPayload): ColorAssignmentsS2CPayload {
            val buf = buffer()
            ColorAssignmentsS2CPayload.CODEC.encode(buf, payload)
            return ColorAssignmentsS2CPayload.CODEC.decode(buf)
        }
    }

    @Test
    fun `roundtrip preserves normal assignments`() {
        val payload = ColorAssignmentsS2CPayload(
            listOf(
                Identifier.withDefaultNamespace("copper_block") to 12,
                Identifier.withDefaultNamespace("dirt") to 12,
            ),
        )

        assertEquals(payload, roundtrip(payload))
    }

    @Test
    fun `roundtrip preserves empty assignments`() {
        assertEquals(ColorAssignmentsS2CPayload(emptyList()), roundtrip(ColorAssignmentsS2CPayload(emptyList())))
    }

    @Test
    fun `decode rejects dye ordinals outside zero through fifteen`() {
        val buf = buffer()
        ColorAssignmentsS2CPayload.CODEC.encode(
            buf,
            ColorAssignmentsS2CPayload(listOf(Identifier.withDefaultNamespace("dirt") to 16)),
        )

        assertThrows(IllegalArgumentException::class.java) {
            ColorAssignmentsS2CPayload.CODEC.decode(buf)
        }
    }

    @Test
    fun `payload id uses the mod namespace`() {
        assertEquals(MOD_ID, ColorAssignmentsS2CPayload.TYPE.id().namespace)
    }
}
