package net.yukulab.colorprogress.iris

import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.ShaderPropertiesHook
import net.yukulab.colorprogress.client.compat.LeashShaderMarker
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.color.EntityColorBindings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class LeashRecompileTest {
    @TempDir
    lateinit var directory: Path

    @AfterEach
    fun reset() {
        ColorOverrides.applySynced(emptyMap())
        ColorLookup.invalidateCache()
        LeashShaderMarker.forgetCompiled()
    }

    private fun compileLeash() = LeashShaderMarker.mark(LeashShaderMarker.LEASH_PROGRAM, LeashShaderMarker.UNMARKED)

    private fun assign(color: DyeColor) = ColorOverrides.set(EntityColorBindings.LEASH_ITEM, color, directory.resolve("overrides.toml"))

    @Test
    fun `a sync that leaves the properties unchanged still recompiles a leash built before it`() {
        // Given: the leash was compiled with the local assignment, the properties file already holds the server's.
        assign(DyeColor.BROWN)
        assertEquals("const int COLORPROGRESS_LEASH_COLOR_ID = ${colorId(DyeColor.BROWN)};", compileLeash())
        ColorOverrides.applySynced(mapOf(EntityColorBindings.LEASH_ITEM to DyeColor.LIME))
        ColorLookup.invalidateCache()
        val properties = directory.resolve("entity.properties")
        writeIfChanged(properties, renderEntityPropertiesFile())
        // When: the sync handler regenerates the properties.
        val propertiesChanged = writeIfChanged(properties, renderEntityPropertiesFile())
        val stale = ShaderPropertiesHook.leashIsStale()
        // Then
        assertFalse(propertiesChanged, "nothing in the properties changed")
        assertTrue(stale, "the compiled leash still carries the old color")
        assertFalse(ShaderPropertiesHook.leashIsStale(), "one reload request per stale compile")
    }

    @Test
    fun `the recompiled leash is current again`() {
        // Given
        assign(DyeColor.BROWN)
        compileLeash()
        assign(DyeColor.LIME)
        assertTrue(LeashShaderMarker.isStale())
        // When
        val recompiled = compileLeash()
        // Then
        assertEquals("const int COLORPROGRESS_LEASH_COLOR_ID = ${colorId(DyeColor.LIME)};", recompiled)
        assertFalse(LeashShaderMarker.isStale())
        assertFalse(ShaderPropertiesHook.leashIsStale())
    }

    @Test
    fun `no compiled leash or an unchanged color never requests a reload`() {
        // Given
        assign(DyeColor.BROWN)
        assertFalse(ShaderPropertiesHook.leashIsStale(), "nothing compiled yet")
        compileLeash()
        // Then
        assertFalse(ShaderPropertiesHook.leashIsStale(), "compiled with the current color")
        ColorOverrides.remove(EntityColorBindings.LEASH_ITEM, directory.resolve("overrides.toml"))
        ColorLookup.invalidateCache()
        assertTrue(ShaderPropertiesHook.leashIsStale(), "the assignment was removed")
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
