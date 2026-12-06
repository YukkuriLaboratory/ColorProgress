package net.yukulab.colorprogress

import me.shedaniel.autoconfig.annotation.Config
import me.shedaniel.autoconfig.serializer.Toml4jConfigSerializer
import me.shedaniel.autoconfig.util.Utils
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.reflect.Modifier
import java.nio.file.Files

/**
 * The public release ships the owner's `general.toml` as the code defaults. The fixture is that file as delivered;
 * its only known mistake is the boss id `minecraft:evorker`, which is the evoker.
 */
class ModConfigPublicReleaseTest {
    @Test
    fun `the delivered general toml has the built-in defaults in all 54 entries apart from the evorker typo`() {
        val delivered = withConfigFile(fixture()) { it.deserialize() }

        val expected = flatten(ModConfig())
        val actual = flatten(delivered)

        assertEquals(54, expected.size, "entries of general.toml: ${expected.keys}")
        assertEquals(expected.keys, actual.keys)
        val different = expected.keys.filter { expected[it] != actual[it] }
        assertEquals(listOf("bossColors"), different, different.joinToString { "$it: ${expected[it]} vs ${actual[it]}" })
        assertEquals(
            ModConfig().bossColors.map { it.replace("minecraft:evoker=", "minecraft:evorker=") },
            delivered.bossColors,
        )
        assertTrue("minecraft:evoker=gray" in ModConfig().bossColors)
    }

    @Test
    fun `explicit values of an existing file win and the rest takes the new defaults`() {
        val partial = """
            [requiredTypesPerColor]
            white = 2
            [gontaro.phaseSummonMultipliers]
            lime = 1.0
            [restrictions]
            endPortal = true
        """.trimIndent() + "\n"

        val loaded = withConfigFile(partial) { it.deserialize() }

        assertEquals(2, loaded.requiredTypesFor(DyeColor.WHITE))
        assertEquals(45, loaded.requiredTypesFor(DyeColor.ORANGE))
        assertEquals(1.0, loaded.gontaro.phaseSummonMultipliers.lime)
        assertEquals(4.0, loaded.gontaro.phaseSummonMultipliers.pink)
        assertTrue(loaded.restrictions.endPortal)
        assertEquals(false, loaded.restrictions.netherPortal)
    }

    private fun fixture(): String =
        checkNotNull(javaClass.classLoader.getResourceAsStream("general.toml")) { "general.toml fixture" }.reader().readText()

    private fun <T> withConfigFile(content: String, block: (Toml4jConfigSerializer<ModConfig>) -> T): T {
        val definition = ModConfig::class.java.getAnnotation(Config::class.java)
        val serializer = Toml4jConfigSerializer(definition, ModConfig::class.java)
        val path = Utils.getConfigFolder().resolve("${definition.name}.toml")
        val previous = if (Files.exists(path)) Files.readAllBytes(path) else null
        try {
            Files.createDirectories(path.parent)
            Files.writeString(path, content)
            return block(serializer)
        } finally {
            if (previous == null) Files.deleteIfExists(path) else Files.write(path, previous)
        }
    }

    private fun flatten(root: Any): Map<String, Any?> = buildMap { collect(root, "", this) }

    private fun collect(owner: Any, prefix: String, into: MutableMap<String, Any?>) {
        for (field in owner.javaClass.declaredFields) {
            if (Modifier.isStatic(field.modifiers) || field.isSynthetic) continue
            field.isAccessible = true
            val value = field.get(owner)
            val name = prefix + field.name
            if (value != null && value.javaClass.name.startsWith("net.yukulab.colorprogress.ModConfig$")) {
                collect(value, "$name.", into)
            } else {
                into[name] = value
            }
        }
    }
}
