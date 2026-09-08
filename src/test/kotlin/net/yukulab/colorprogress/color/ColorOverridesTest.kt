package net.yukulab.colorprogress.color

import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class ColorOverridesTest {
    @TempDir
    lateinit var directory: Path

    private val sword = Identifier.fromNamespaceAndPath("minecraft", "diamond_sword")

    @Test
    fun `parses valid assignments without bootstrapping registries`() {
        assertEquals(mapOf(sword to DyeColor.BLUE), ColorOverrides.parse("[overrides]\n\"$sword\" = \"blue\""))
    }

    @Test
    fun `warns and skips unknown identifiers invalid identifiers and typo colors`() {
        val warnings = mutableListOf<String>()
        val content = """
            [overrides]
            "minecraft:diamond_sword" = "blue"
            "minecraft:missing_item" = "red"
            "Bad ID" = "green"
            "minecraft:stone" = "bleu"
            "minecraft:dirt" = 123
        """.trimIndent()
        val parsed = ColorOverrides.parse(content, { it.path != "missing_item" }, warnings::add)
        assertEquals(mapOf(sword to DyeColor.BLUE), parsed)
        assertEquals(4, warnings.size)
    }

    @Test
    fun `renders quoted identifiers and round trips every color`() {
        val entries = DyeColor.VALUES.associate { Identifier.fromNamespaceAndPath("test", "item.${it.getName()}") to it }
        val rendered = ColorOverrides.render(entries)
        assertTrue(rendered.contains("\"test:item.light_blue\""))
        assertEquals(entries, ColorOverrides.parse(rendered))
    }

    @Test
    fun `missing and empty overrides sections parse as empty`() {
        listOf("", "# comment", "[other]\nx = 1", "[overrides]", ColorOverrides.render(emptyMap())).forEach {
            assertTrue(ColorOverrides.parse(it).isEmpty(), it)
        }
    }

    @Test
    fun `malformed TOML and wrong table type warn and return empty`() {
        listOf("[overrides", "[overrides]\ninvalid =", "overrides = 42").forEach {
            val warnings = mutableListOf<String>()
            assertTrue(ColorOverrides.parse(it, warn = warnings::add).isEmpty())
            assertEquals(1, warnings.size, it)
        }
    }

    @Test
    fun `persists and replaces a file without leaving a temporary sibling`() {
        val path = directory.resolve("nested/color-assignments.toml")
        ColorOverrides.persist(path, mapOf(sword to DyeColor.BLUE))
        assertEquals(mapOf(sword to DyeColor.BLUE), ColorOverrides.parse(Files.readString(path)))
        ColorOverrides.persist(path, emptyMap())
        assertTrue(ColorOverrides.parse(Files.readString(path)).isEmpty())
        assertFalse(Files.exists(path.resolveSibling("color-assignments.toml.tmp")))
    }
}
