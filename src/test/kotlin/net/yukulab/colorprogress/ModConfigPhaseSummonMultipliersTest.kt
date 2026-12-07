package net.yukulab.colorprogress

import me.shedaniel.autoconfig.annotation.Config
import me.shedaniel.autoconfig.serializer.Toml4jConfigSerializer
import me.shedaniel.autoconfig.util.Utils
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

class ModConfigPhaseSummonMultipliersTest {
    @Test
    fun `every non-red color defaults to 4_0 and red has no field`() {
        val multipliers = ModConfig().gontaro.phaseSummonMultipliers
        DyeColor.entries.forEach { assertEquals(defaultFor(it), multipliers.multiplierFor(it), "$it") }
        val fieldNames = ModConfig.GontaroBoss.PhaseSummonMultipliers::class.java.declaredFields.map { it.name }.toSet()
        assertEquals(DyeColor.entries.filter { it != DyeColor.RED }.map { it.getName() }.toSet(), fieldNames)
        assertFalse("red" in fieldNames)
    }

    @Test
    fun `accessor reflects each field and ignores red`() {
        for (color in DyeColor.entries.filter { it != DyeColor.RED }) {
            val multipliers = ModConfig.GontaroBoss.PhaseSummonMultipliers()
            val field = ModConfig.GontaroBoss.PhaseSummonMultipliers::class.java.getDeclaredField(color.getName())
            field.isAccessible = true
            field.setDouble(multipliers, 2.5)
            DyeColor.entries.forEach { assertEquals(if (it == color) 2.5 else defaultFor(it), multipliers.multiplierFor(it), "$color/$it") }
        }
    }

    @Test
    fun `invalid values are clamped or reset and validatePostLoad rewrites them`() {
        val cases = listOf(
            -1.0 to 0.1,
            0.0 to 0.1,
            0.05 to 0.1,
            0.1 to 0.1,
            0.75 to 0.75,
            3.0 to 3.0,
            10.0 to 10.0,
            100.0 to 10.0,
            Double.NaN to 1.0,
            Double.POSITIVE_INFINITY to 1.0,
            Double.NEGATIVE_INFINITY to 1.0,
        )
        for ((value, expected) in cases) {
            val config = ModConfig()
            config.gontaro.summonCount = 7
            config.gontaro.phaseSummonMultipliers.orange = value
            config.gontaro.phaseSummonMultipliers.black = value
            assertEquals(expected, config.gontaro.phaseSummonMultipliers.multiplierFor(DyeColor.ORANGE), "raw $value")
            config.validatePostLoad()
            assertEquals(expected, config.gontaro.phaseSummonMultipliers.orange)
            assertEquals(expected, config.gontaro.phaseSummonMultipliers.black)
            assertEquals(4.0, config.gontaro.phaseSummonMultipliers.white)
            assertEquals(7, config.gontaro.summonCount)
        }
    }

    @Test
    fun `real serializer roundtrips the nested table and legacy files without it keep defaults`() {
        val definition = ModConfig::class.java.getAnnotation(Config::class.java)
        val serializer = Toml4jConfigSerializer(definition, ModConfig::class.java)
        val path = Utils.getConfigFolder().resolve("${definition.name}.toml")
        val previous = if (Files.exists(path)) Files.readAllBytes(path) else null
        try {
            val config = ModConfig()
            config.gontaro.phaseSummonMultipliers.cyan = 2.5
            serializer.serialize(config)
            val toml = Files.readString(path)
            assertTrue(toml.contains("[gontaro.phaseSummonMultipliers]"), toml)
            val section = toml.substringAfter("[gontaro.phaseSummonMultipliers]").lineSequence().drop(1)
                .takeWhile { !it.trimStart().startsWith("[") }.map { it.trim() }.filter { it.isNotEmpty() }.toList()
            assertTrue("cyan = 2.5" in section, section.toString())
            assertEquals(15, section.size, section.toString())
            assertTrue(section.none { it.startsWith("red") }, section.toString())
            val loaded = serializer.deserialize()
            assertEquals(2.5, loaded.gontaro.phaseSummonMultipliers.cyan)
            assertEquals(4.0, loaded.gontaro.phaseSummonMultipliers.white)

            Files.writeString(path, "[gontaro]\nsummonCount = 9\n")
            val legacy = serializer.deserialize()
            assertEquals(9, legacy.gontaro.summonCount)
            DyeColor.entries.forEach { assertEquals(defaultFor(it), legacy.gontaro.phaseSummonMultipliers.multiplierFor(it)) }

            Files.writeString(path, "[gontaro.phaseSummonMultipliers]\nlime = 2.0\n")
            val partial = serializer.deserialize()
            assertEquals(2.0, partial.gontaro.phaseSummonMultipliers.lime)
            assertEquals(4.0, partial.gontaro.phaseSummonMultipliers.pink)
        } finally {
            if (previous != null) Files.write(path, previous) else Files.deleteIfExists(path)
        }
    }

    private fun defaultFor(color: DyeColor) = if (color == DyeColor.RED) 1.0 else 4.0
}
