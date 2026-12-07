package net.yukulab.colorprogress.state

import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtOps
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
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
    fun `the starter altar flag is saved and a save without it reads as not granted`() {
        val state = ColorProgressState()
        assertFalse(state.starterAltarGranted)
        val untouched = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow()
        assertFalse(ColorProgressState.CODEC.parse(NbtOps.INSTANCE, untouched).getOrThrow().starterAltarGranted)
        val legacy = (untouched as CompoundTag).copy().also { it.remove("starter_altar_granted") }
        assertFalse(ColorProgressState.CODEC.parse(NbtOps.INSTANCE, legacy).getOrThrow().starterAltarGranted)

        state.setDirty(false)
        state.markStarterAltarGranted()
        assertTrue(state.isDirty)
        state.setDirty(false)
        state.markStarterAltarGranted()
        assertFalse(state.isDirty, "marking again changes nothing")

        val encoded = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow()
        assertTrue(ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow().starterAltarGranted)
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
    fun `offered display names survive codec round trip per color`() {
        val state = ColorProgressState()
        val potion = Identifier.parse("minecraft:potion")
        state.addOffered(DyeColor.RED, potion, Component.translatable("item.minecraft.potion.effect.healing"))
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:red_wool"))
        state.addOffered(DyeColor.BLUE, potion, Component.translatable("item.minecraft.potion.effect.swiftness"))

        val encoded = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow()
        val decoded = ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow()

        fun translatableKey(component: Component): String = (component.contents as TranslatableContents).key
        assertEquals(
            "item.minecraft.potion.effect.healing",
            translatableKey(decoded.offeredNames.getValue(DyeColor.RED).getValue(potion)),
        )
        assertFalse(decoded.offeredNames.getValue(DyeColor.RED).containsKey(Identifier.parse("minecraft:red_wool")))
        assertEquals(
            "item.minecraft.potion.effect.swiftness",
            translatableKey(decoded.offeredNames.getValue(DyeColor.BLUE).getValue(potion)),
        )
    }

    @Test
    fun `duplicate offering keeps the first stored display name`() {
        val state = ColorProgressState()
        val potion = Identifier.parse("minecraft:potion")
        assertTrue(state.addOffered(DyeColor.RED, potion, Component.translatable("item.minecraft.potion.effect.healing")))

        assertFalse(state.addOffered(DyeColor.RED, potion, Component.translatable("item.minecraft.potion.effect.poison")))
        assertEquals(
            "item.minecraft.potion.effect.healing",
            (state.offeredNames.getValue(DyeColor.RED).getValue(potion).contents as TranslatableContents).key,
        )
    }

    @Test
    fun `removeOffered clears stored display names for the color`() {
        val state = ColorProgressState()
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:potion"), Component.translatable("item.minecraft.potion.effect.healing"))
        assertTrue(state.removeOffered(DyeColor.RED))
        assertTrue(state.offeredNames[DyeColor.RED].isNullOrEmpty())
    }

    @Test
    fun `offered potion tints survive codec round trip per color`() {
        val state = ColorProgressState()
        val potion = Identifier.parse("minecraft:potion")
        state.addOffered(DyeColor.RED, potion, tint = 0xF82423)
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:red_wool"))
        state.addOffered(DyeColor.BLUE, potion, tint = -13083194)

        val encoded = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow()
        val decoded = ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow()

        assertEquals(0xF82423, decoded.offeredTints.getValue(DyeColor.RED).getValue(potion))
        assertFalse(decoded.offeredTints.getValue(DyeColor.RED).containsKey(Identifier.parse("minecraft:red_wool")))
        assertEquals(-13083194, decoded.offeredTints.getValue(DyeColor.BLUE).getValue(potion))
    }

    @Test
    fun `old saves without potion tints default to empty`() {
        val state = ColorProgressState()
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:potion"), tint = 0xF82423)
        val encoded = ColorProgressState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow() as CompoundTag
        encoded.getListOrEmpty("offered").forEach { entry -> (entry as CompoundTag).remove("tints") }

        val decoded = ColorProgressState.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow()

        assertTrue(decoded.offeredTints.getValue(DyeColor.RED).isEmpty())
    }

    @Test
    fun `removeOffered clears stored potion tints for the color`() {
        val state = ColorProgressState()
        state.addOffered(DyeColor.RED, Identifier.parse("minecraft:potion"), tint = 0xF82423)
        assertTrue(state.removeOffered(DyeColor.RED))
        assertTrue(state.offeredTints[DyeColor.RED].isNullOrEmpty())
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
