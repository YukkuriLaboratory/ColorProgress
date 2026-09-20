package net.yukulab.colorprogress.state

import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtOps
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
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
    fun `offered insertion order survives codec round trip`() {
        val state = ColorProgressState()
        val ids = listOf("snow_block", "white_wool", "quartz_block").map { Identifier.parse("minecraft:$it") }
        ids.forEach { assertTrue(state.addOffered(DyeColor.WHITE, it)) }

        val encoded = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow()
        val decoded = ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow()

        assertEquals(ids, decoded.offered.getValue(DyeColor.WHITE).toList())
    }

    @Test
    fun `re-offering a duplicate id keeps its original position and returns false`() {
        val state = ColorProgressState()
        val ids = listOf("snow_block", "white_wool", "quartz_block").map { Identifier.parse("minecraft:$it") }
        ids.forEach { assertTrue(state.addOffered(DyeColor.WHITE, it)) }
        state.setDirty(false)

        assertFalse(state.addOffered(DyeColor.WHITE, ids.first()))
        assertEquals(ids, state.offered.getValue(DyeColor.WHITE).toList())
        assertFalse(state.isDirty)
    }

    @Test
    fun `codec round trip preserves unlocked colors and offered item ids`() {
        val state = ColorProgressState()
        state.unlock(DyeColor.BLUE)
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:red_wool"))
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:red_concrete"))
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:red_terracotta"))

        val encoded = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow() as CompoundTag
        val decoded = ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow()

        assertEquals(state.unlocked, decoded.unlocked)
        assertEquals(state.offered, decoded.offered)
        assertEquals(1 shl DyeColor.BLUE.ordinal, decoded.unlockedMask())
        assertEquals(3, decoded.counts()[DyeColor.RED.ordinal])
    }

    @Test
    fun `codec preserves altar position and supports old saves without it`() {
        val state = ColorProgressState()
        val position = BlockPos(-123, 64, 456)
        state.setAltarPos(position)
        assertTrue(state.isDirty)

        val encoded = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow() as CompoundTag
        assertEquals(position, ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow().altarPos)

        encoded.remove("altar_pos")
        assertNull(ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow().altarPos)

        state.setDirty(false)
        state.setAltarPos(null)
        assertTrue(state.isDirty)
        val cleared = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow()
        assertNull(ColorProgressState.CODEC.parse(NbtOps.INSTANCE, cleared).getOrThrow().altarPos)
    }

    @Test
    fun `codec round trip preserves forced grayscale`() {
        val state = ColorProgressState()
        state.unlock(DyeColor.BLUE)
        state.setGrayscaleForced(true)

        val encoded = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow()
        val decoded = ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow()

        assertTrue(decoded.grayscaleForced)
        assertEquals(1 shl DyeColor.BLUE.ordinal, decoded.unlockedMask())
    }

    @Test
    fun `old saves without grayscale forced default to false`() {
        val state = ColorProgressState()
        state.setGrayscaleForced(true)
        val encoded = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow() as CompoundTag
        encoded.remove("grayscale_forced")

        val decoded = ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow()

        assertFalse(decoded.grayscaleForced)
    }

    @Test
    fun `grayscale forced marks dirty only when changed`() {
        val state = ColorProgressState()
        assertFalse(state.grayscaleForced)
        state.setDirty(false)

        state.setGrayscaleForced(true)
        assertTrue(state.grayscaleForced)
        assertTrue(state.isDirty)

        state.setDirty(false)
        state.setGrayscaleForced(true)
        assertFalse(state.isDirty)
        assertTrue(state.grayscaleForced)

        state.setGrayscaleForced(false)
        assertTrue(state.isDirty)
        assertFalse(state.grayscaleForced)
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
            (state.offered as MutableMap<DyeColor, List<Identifier>>).remove(DyeColor.RED)
        }
        assertThrows(UnsupportedOperationException::class.java) {
            @Suppress("UNCHECKED_CAST")
            (state.offered.getValue(DyeColor.RED) as MutableList<Identifier>).remove(redWool)
        }
    }
}
