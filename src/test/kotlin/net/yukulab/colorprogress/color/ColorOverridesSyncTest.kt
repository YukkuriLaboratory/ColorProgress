package net.yukulab.colorprogress.color

import net.minecraft.SharedConstants
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class ColorOverridesSyncTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `applySynced replaces assignments without writing local file and invalidates lookup`() {
        val path = directory.resolve("color-assignments.toml")
        val id = Identifier.withDefaultNamespace("copper_block")
        val local = ColorOverrides.render(mapOf(id to DyeColor.ORANGE))
        Files.writeString(path, local)
        ColorOverrides.load(path) { true }
        val before = ColorLookup.resolveSource(id).color

        ColorOverrides.applySynced(mapOf(id to DyeColor.BROWN))

        assertEquals(DyeColor.BROWN, ColorOverrides.colorFor(id))
        assertEquals(DyeColor.BROWN, ColorLookup.resolveSource(id).color)
        assertNotEquals(DyeColor.BROWN, before)
        assertEquals(local, Files.readString(path))
    }

    @Test
    fun `load restores local assignments after synced assignments`() {
        val path = directory.resolve("color-assignments.toml")
        val id = Identifier.withDefaultNamespace("copper_block")
        Files.writeString(path, ColorOverrides.render(mapOf(id to DyeColor.ORANGE)))
        ColorOverrides.applySynced(mapOf(id to DyeColor.BROWN))

        ColorOverrides.load(path) { true }

        assertEquals(mapOf(id to DyeColor.ORANGE), ColorOverrides.entries())
    }

    @Test
    fun `set and remove persist while applySynced does not`() {
        val path = directory.resolve("color-assignments.toml")
        val id = Identifier.withDefaultNamespace("dirt")
        ColorOverrides.load(path) { true }
        ColorOverrides.set(id, DyeColor.BROWN, path)
        assertTrue(ColorOverrides.parse(Files.readString(path)).containsKey(id))

        ColorOverrides.applySynced(emptyMap())
        assertTrue(ColorOverrides.parse(Files.readString(path)).containsKey(id))
        assertTrue(ColorOverrides.remove(id, path))
        assertTrue(ColorOverrides.parse(Files.readString(path)).isEmpty())
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}
