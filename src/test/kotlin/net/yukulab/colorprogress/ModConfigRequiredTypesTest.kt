package net.yukulab.colorprogress

import me.shedaniel.autoconfig.annotation.Config
import me.shedaniel.autoconfig.serializer.Toml4jConfigSerializer
import me.shedaniel.autoconfig.util.Utils
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

class ModConfigRequiredTypesTest {
    @Test
    fun `accessor reflects field changes without affecting other colors`() {
        val config = ModConfig()
        config.requiredTypesPerColor.light_blue = 3

        DyeColor.entries.forEach { color ->
            assertEquals(if (color == DyeColor.LIGHT_BLUE) 3 else DEFAULT_REQUIRED.getValue(color), config.requiredTypesFor(color))
        }
    }

    @Test
    fun `setter preserves zero and negative requirements for every color`() {
        val config = ModConfig()
        DyeColor.entries.forEach { color ->
            val field = ModConfig.RequiredTypesPerColor::class.java.getDeclaredField(color.getName())
            field.isAccessible = true
            listOf(0, -2, 3).forEach { value ->
                config.requiredTypesPerColor.set(color, value)
                assertEquals(value, field.getInt(config.requiredTypesPerColor))
                assertEquals(value, config.requiredTypesFor(color))
            }
        }
    }

    @Test
    fun `real serializer roundtrips defaults and loads legacy partial color table`() {
        val definition = ModConfig::class.java.getAnnotation(Config::class.java)
        val serializer = Toml4jConfigSerializer(definition, ModConfig::class.java)
        val path = Utils.getConfigFolder().resolve("${definition.name}.toml")
        val previous = if (Files.exists(path)) Files.readAllBytes(path) else null
        try {
            serializer.serialize(ModConfig())
            val toml = Files.readString(path)
            assertTrue(toml.contains("[requiredTypesPerColor]"))
            assertTrue(toml.contains("white = 25"))
            val defaults = serializer.deserialize()
            DyeColor.entries.forEach { assertEquals(DEFAULT_REQUIRED.getValue(it), defaults.requiredTypesFor(it)) }

            Files.writeString(path, "[requiredTypesPerColor]\nwhite = 2\n")
            val legacy = serializer.deserialize()
            DyeColor.entries.forEach { color ->
                assertEquals(if (color == DyeColor.WHITE) 2 else DEFAULT_REQUIRED.getValue(color), legacy.requiredTypesFor(color))
            }
        } finally {
            if (previous == null) Files.deleteIfExists(path) else Files.write(path, previous)
        }
    }

    private companion object {
        // white to black, the order of DyeColor
        val DEFAULT_REQUIRED = DyeColor.entries.zip(listOf(25, 45, 18, 15, 40, 20, 25, 25, 15, 20, 15, 10, 25, 40, 35, 25)).toMap()
    }
}
