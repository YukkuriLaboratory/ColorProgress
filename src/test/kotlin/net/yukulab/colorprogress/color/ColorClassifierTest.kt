package net.yukulab.colorprogress.color

import net.minecraft.SharedConstants
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class ColorClassifierTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test
    fun `classifies curated vanilla exceptions`() {
        val expected =
            mapOf(
                "crafting_table" to DyeColor.BROWN,
                "acacia_log" to DyeColor.ORANGE,
                "water" to DyeColor.BLUE,
                "water_bucket" to DyeColor.BLUE,
                "glass" to DyeColor.WHITE,
                "ice" to DyeColor.LIGHT_BLUE,
                "packed_ice" to DyeColor.BLUE,
                "blue_ice" to DyeColor.BLUE,
                "gold_ingot" to DyeColor.YELLOW,
            )

        expected.forEach { (path, color) ->
            assertEquals(color, ColorClassifier.classify(minecraftId(path)), path)
        }
    }

    @Test
    fun `matches multi-word dye names before single-word names`() {
        assertEquals(DyeColor.WHITE, ColorClassifier.classify(minecraftId("white_wool")))
        assertEquals(DyeColor.LIGHT_BLUE, ColorClassifier.classify(minecraftId("light_blue_wool")))
        assertEquals(DyeColor.LIGHT_GRAY, ColorClassifier.classify(minecraftId("light_gray_concrete")))
        assertEquals(DyeColor.RED, ColorClassifier.classify(minecraftId("red_wool")))
        assertEquals(DyeColor.BLACK, ColorClassifier.classify(minecraftId("black_wool")))
    }

    @Test
    fun `uses token boundaries and material fallbacks`() {
        assertEquals(DyeColor.RED, ColorClassifier.classify(minecraftId("redstone")))
        assertEquals(DyeColor.BROWN, ColorClassifier.classify(minecraftId("oak_log")))
        assertEquals(DyeColor.GRAY, ColorClassifier.classify(minecraftId("stone")))
        assertEquals(DyeColor.LIGHT_BLUE, ColorClassifier.classify(minecraftId("diamond_ore")))
        assertEquals(DyeColor.PURPLE, ColorClassifier.classify(minecraftId("amethyst_shard")))
        assertEquals(DyeColor.CYAN, ColorClassifier.classify(minecraftId("prismarine_bricks")))
    }

    @Test
    fun `classifies every vanilla item deterministically`() {
        BuiltInRegistries.ITEM.keySet()
            .filter { it.namespace == "minecraft" }
            .forEach { id ->
                val first = ColorClassifier.classify(id)
                assertNotNull(first, id.toString())
                assertEquals(first, ColorClassifier.classify(id), id.toString())
            }
    }

    private fun minecraftId(path: String): Identifier = Identifier.fromNamespaceAndPath("minecraft", path)
}
