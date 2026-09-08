package net.yukulab.colorprogress.iris

import net.minecraft.SharedConstants
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class ShaderPropertiesHookTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `writeIfChanged leaves unchanged content untouched`() {
        val path = directory.resolve("block.properties")
        Files.writeString(path, "unchanged")
        val modified = Files.getLastModifiedTime(path)

        assertFalse(writeIfChanged(path, "unchanged"))
        assertTrue(modified == Files.getLastModifiedTime(path))
        assertTrue(Files.readString(path) == "unchanged")
    }

    @Test
    fun `writeIfChanged atomically rewrites changed content`() {
        val path = directory.resolve("block.properties")
        Files.writeString(path, "old")

        assertTrue(writeIfChanged(path, "new"))
        assertTrue(Files.readString(path) == "new")
    }

    @Test
    fun `override moves copper block to the brown shader id through map seam`() {
        val copper = Identifier.withDefaultNamespace("copper_block")
        val content = renderBlockProperties(mapOf(copper to DyeColor.BROWN))

        assertTrue(content.lineSequence().any { it.startsWith("block.20012=") && it.contains(copper.toString()) })
        assertFalse(content.lineSequence().any { it.startsWith("block.20001=") && it.contains(copper.toString()) })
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
