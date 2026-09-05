package net.yukulab.colorprogress.state

import net.minecraft.SharedConstants
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtOps
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class ColorProgressStateTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test
    fun `codec round trip preserves unlocked colors and offered item ids`() {
        val state = ColorProgressState()
        state.unlock(DyeColor.BLUE)
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:red_wool"))
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:red_concrete"))
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:red_terracotta"))
        state.markAltarPlaced()

        val encoded = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow() as CompoundTag
        val decoded = ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow()

        assertEquals(state.unlocked, decoded.unlocked)
        assertEquals(state.offered, decoded.offered)
        assertEquals(state.isAltarPlaced, decoded.isAltarPlaced)
        assertEquals(1 shl DyeColor.BLUE.ordinal, decoded.unlockedMask())
        assertEquals(3, decoded.counts()[DyeColor.RED.ordinal])
    }

    @Test
    fun `altar placed flag defaults to false and flips once`() {
        val state = ColorProgressState()
        assertFalse(state.isAltarPlaced)
        state.markAltarPlaced()
        assertEquals(true, state.isAltarPlaced)
    }

    @Test
    fun `collection views reject external mutation`() {
        val state = ColorProgressState()
        val redWool = Identifier.parse("minecraft:red_wool")
        state.unlock(DyeColor.BLUE)
        state.addOffered(DyeColor.RED, redWool)

        assertThrows(UnsupportedOperationException::class.java) {
            @Suppress("UNCHECKED_CAST")
            (state.unlocked as MutableSet<DyeColor>).remove(DyeColor.BLUE)
        }
        assertThrows(UnsupportedOperationException::class.java) {
            @Suppress("UNCHECKED_CAST")
            (state.offered as MutableMap<DyeColor, Set<Identifier>>).remove(DyeColor.RED)
        }
        assertThrows(UnsupportedOperationException::class.java) {
            @Suppress("UNCHECKED_CAST")
            (state.offered.getValue(DyeColor.RED) as MutableSet<Identifier>).remove(redWool)
        }
    }
}
