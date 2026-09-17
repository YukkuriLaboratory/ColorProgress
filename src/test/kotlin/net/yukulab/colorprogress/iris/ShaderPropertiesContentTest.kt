package net.yukulab.colorprogress.iris

import net.minecraft.SharedConstants
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.color.ColorClassifier
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.color.CuratedColorMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class ShaderPropertiesContentTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `block entries match default classification when overrides are empty`() {
        // Given
        assertTrue(ColorOverrides.entries().isEmpty())
        val expected = expectedEntries(BuiltInRegistries.BLOCK.keySet())
        // When
        val actual = blockPropertyEntries()
        // Then
        assertEquals(expected, actual)
        assertEquals(DyeColor.entries.toSet(), actual.values.toSet())
        assertEquals(DyeColor.ORANGE, actual[Identifier.withDefaultNamespace("copper_block")])
        assertEquals(DyeColor.BROWN, actual[Identifier.withDefaultNamespace("dirt")])
        assertEquals(DyeColor.BROWN, actual[Identifier.withDefaultNamespace("oak_planks")])
    }

    @Test
    fun `item entries match default classification when overrides are empty`() {
        // Given
        assertTrue(ColorOverrides.entries().isEmpty())
        val expected = expectedEntries(BuiltInRegistries.ITEM.keySet())
        // When
        val actual = itemPropertyEntries()
        // Then
        assertEquals(expected, actual)
        assertEquals(DyeColor.entries.toSet(), actual.values.toSet())
    }

    @Test
    fun `block file partitions identifiers when rendered from the registry`() {
        // Given
        val expected = expectedEntries(BuiltInRegistries.BLOCK.keySet()).keys.map(Identifier::toString).toSet() +
            "colorprogress:altar"
        // When
        val content = renderBlockPropertiesFile()
        // Then
        assertTrue(content.lines().contains("block.10001=colorprogress:altar"))
        assertTrue(content.lines().contains("layer.cutout=colorprogress:altar"))
        val lines = content.lines().filter { it.startsWith("block.") }
        val identifiers = lines.flatMap { it.substringAfter('=').split(' ') }
        assertEquals(17, lines.size)
        assertEquals(expected, identifiers.toSet())
        assertEquals(identifiers.size, identifiers.toSet().size)
    }

    @Test
    fun `item file partitions identifiers when rendered from the registry`() {
        // Given
        val expected = expectedEntries(BuiltInRegistries.ITEM.keySet()).keys.map(Identifier::toString).toSet()
        // When
        val content = renderItemPropertiesFile()
        // Then
        val lines = content.lines().filter(String::isNotEmpty)
        val identifiers = lines.flatMap { it.substringAfter('=').split(' ') }
        assertEquals(16, lines.size)
        assertEquals(expected, identifiers.toSet())
        assertEquals(identifiers.size, identifiers.toSet().size)
    }

    @Test
    fun `default block item override is included in both shader property files`() {
        // Given
        val soulCampfire = Identifier.withDefaultNamespace("soul_campfire")
        assertEquals(DyeColor.GRAY, ColorLookup.resolveSource(soulCampfire).color)
        ColorOverrides.set(soulCampfire, DyeColor.GREEN, directory.resolve("overrides.toml"))
        try {
            // When
            val blockEntries = blockPropertyEntries()
            val itemEntries = itemPropertyEntries()
            val blockContent = renderBlockPropertiesFile()
            val itemContent = renderItemPropertiesFile()

            // Then
            assertEquals(DyeColor.GREEN, blockEntries[soulCampfire])
            assertEquals(DyeColor.GREEN, itemEntries[soulCampfire])
            assertTrue(
                blockContent.lineSequence().any {
                    it.startsWith("block.20013=") && it.contains(soulCampfire.toString())
                },
            )
            assertTrue(
                itemContent.lineSequence().any {
                    it.startsWith("item.20013=") && it.contains(soulCampfire.toString())
                },
            )
        } finally {
            ColorOverrides.remove(soulCampfire, directory.resolve("overrides.toml"))
            ColorOverrides.applySynced(emptyMap())
            ColorLookup.invalidateCache()
        }
    }

    private fun expectedEntries(ids: Set<Identifier>): Map<Identifier, DyeColor> = ids
        .filter { it.namespace == "minecraft" }
        .mapNotNull { id -> (CuratedColorMap[id] ?: ColorClassifier.classifyOrNull(id))?.let { id to it } }
        .toMap()

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}
