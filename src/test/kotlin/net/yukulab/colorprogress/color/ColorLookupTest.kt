package net.yukulab.colorprogress.color

import net.minecraft.SharedConstants
import net.minecraft.core.component.DataComponentMap
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.item.alchemy.Potions
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CaveVines
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional

class ColorLookupTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `overrides apply to items and blocks after invalidation and persist through reload`() {
        val path = directory.resolve("color-assignments.toml")
        val id = BuiltInRegistries.ITEM.getKey(Items.STONE)
        ColorOverrides.load(path) { true }
        try {
            val original = ColorLookup.colorOf(Items.STONE)
            ColorLookup.colorOf(Blocks.STONE.defaultBlockState())
            ColorOverrides.set(id, DyeColor.PINK, path)
            assertEquals(ColorSource(DyeColor.PINK, ColorSource.Kind.OVERRIDE), ColorLookup.resolveSource(id))
            assertEquals(original, ColorLookup.colorOf(Items.STONE))
            ColorLookup.invalidateCache()
            assertEquals(DyeColor.PINK, ColorLookup.colorOf(Items.STONE))
            assertEquals(DyeColor.PINK, ColorLookup.colorOf(Blocks.STONE.defaultBlockState()))
            assertEquals(ColorSource(DyeColor.PINK, ColorSource.Kind.OVERRIDE), ColorLookup.resolveSource(id))
            val snapshot = ColorOverrides.entries()
            ColorOverrides.load(path) { true }
            assertEquals(DyeColor.PINK, ColorLookup.colorOf(Items.STONE))
            assertTrue(ColorOverrides.remove(id, path))
            assertFalse(ColorOverrides.remove(id, path))
            assertEquals(ColorSource(DyeColor.GRAY, ColorSource.Kind.CLASSIFIER), ColorLookup.resolveSource(id))
            ColorLookup.invalidateCache()
            assertEquals(original, ColorLookup.colorOf(Items.STONE))
            assertEquals(mapOf(id to DyeColor.PINK), snapshot)
            assertTrue(ColorOverrides.parse(Files.readString(path)).isEmpty())
        } finally {
            Files.writeString(path, "[overrides]\n")
            ColorOverrides.load(path) { true }
        }
    }

    @Test
    fun `source distinguishes curated classifier gray classifier and default`() {
        fun source(path: String) = ColorLookup.resolveSource(
            Identifier.fromNamespaceAndPath("minecraft", path),
        )
        assertEquals(ColorSource(DyeColor.BROWN, ColorSource.Kind.CURATED), source("crafting_table"))
        assertEquals(ColorSource(DyeColor.LIGHT_BLUE, ColorSource.Kind.CLASSIFIER), source("diamond_sword"))
        assertEquals(ColorSource(DyeColor.GRAY, ColorSource.Kind.CLASSIFIER), source("gray_thing"))
        assertEquals(ColorSource(DyeColor.GRAY, ColorSource.Kind.DEFAULT), source("unrecognized_thing"))
    }

    @Test
    fun `glow berry vines take orange only while bearing berries unless overridden`() {
        val path = directory.resolve("color-assignments.toml")
        ColorOverrides.load(path) { true }
        try {
            for (block in listOf(Blocks.CAVE_VINES, Blocks.CAVE_VINES_PLANT)) {
                val bare = block.defaultBlockState().setValue(CaveVines.BERRIES, false)
                val fruiting = block.defaultBlockState().setValue(CaveVines.BERRIES, true)
                assertEquals(DyeColor.LIME, ColorLookup.colorOf(bare), "$block bare")
                assertEquals(DyeColor.ORANGE, ColorLookup.colorOf(fruiting), "$block fruiting")
                ColorOverrides.set(BuiltInRegistries.BLOCK.getKey(block), DyeColor.PURPLE, path)
                ColorLookup.invalidateCache()
                assertEquals(DyeColor.PURPLE, ColorLookup.colorOf(bare), "$block bare override")
                assertEquals(DyeColor.PURPLE, ColorLookup.colorOf(fruiting), "$block fruiting override")
            }
            assertEquals(DyeColor.ORANGE, ColorLookup.colorOf(Items.GLOW_BERRIES))
        } finally {
            Files.writeString(path, "[overrides]\n")
            ColorOverrides.load(path) { true }
        }
    }

    @Test
    fun `overrides accept block-only identifiers and still reject unknown ones`() {
        assertTrue(ColorOverrides.isKnown(Identifier.withDefaultNamespace("tall_seagrass")))
        assertTrue(ColorOverrides.isKnown(Identifier.withDefaultNamespace("big_dripleaf_stem")))
        assertTrue(ColorOverrides.isKnown(Identifier.withDefaultNamespace("cave_vines_plant")))
        assertTrue(ColorOverrides.isKnown(Identifier.withDefaultNamespace("seagrass")))
        assertFalse(ColorOverrides.isKnown(Identifier.withDefaultNamespace("missing_block")))
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
            Items.DIAMOND.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY)
            potionItems.forEach { it.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY) }
        }

        private val potionItems get() = listOf(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION, Items.TIPPED_ARROW)
    }

    @Test
    fun `all potion containers classify near all sixteen dye endpoints`() {
        val endpoints = listOf(
            16383997 to DyeColor.WHITE, 16351260 to DyeColor.ORANGE, 13061820 to DyeColor.MAGENTA,
            3847129 to DyeColor.LIGHT_BLUE, 16701500 to DyeColor.YELLOW, 8439582 to DyeColor.LIME,
            15961001 to DyeColor.PINK, 4673361 to DyeColor.GRAY, 10329494 to DyeColor.LIGHT_GRAY,
            1481883 to DyeColor.CYAN, 8991415 to DyeColor.PURPLE, 3949737 to DyeColor.BLUE,
            8606769 to DyeColor.BROWN, 6192149 to DyeColor.GREEN, 11546149 to DyeColor.RED,
            1908000 to DyeColor.BLACK,
        )
        potionItems.forEach { item ->
            endpoints.forEach { (rgb, expected) ->
                assertEquals(expected, ColorLookup.colorOf(potion(item, rgb)), "$item rgb=$rgb")
            }
        }
    }

    @Test
    fun `custom color overrides potion effects and alpha is ignored`() {
        potionItems.forEach { item ->
            val stack = potion(item, 0xB02E26)
            stack.set(DataComponents.POTION_CONTENTS, stack.get(DataComponents.POTION_CONTENTS)!!.withPotion(Potions.POISON))
            assertEquals(DyeColor.RED, ColorLookup.colorOf(stack))
            stack.set(DataComponents.POTION_CONTENTS, PotionContents(Potions.POISON))
            // Poison is chromatic: the saturation gate excludes the old LIGHT_GRAY match.
            assertEquals(DyeColor.GREEN, ColorLookup.colorOf(stack))
            assertEquals(DyeColor.RED, ColorLookup.colorOf(potion(item, 0xFFB02E26.toInt())))
        }
    }

    @Test
    fun `water and empty contents are blue but missing component uses id fallback`() {
        potionItems.forEach { item ->
            val stack = ItemStack(item)
            stack.set(DataComponents.POTION_CONTENTS, PotionContents(Potions.WATER))
            assertEquals(DyeColor.BLUE, ColorLookup.colorOf(stack))
            stack.set(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)
            assertEquals(DyeColor.BLUE, ColorLookup.colorOf(stack))
            stack.remove(DataComponents.POTION_CONTENTS)
            assertEquals(DyeColor.GRAY, ColorLookup.colorOf(stack))
        }
    }

    @Test
    fun `id cache and different contents never contaminate potion stack queries`() {
        potionItems.forEach { item ->
            ColorLookup.invalidateCache()
            assertEquals(DyeColor.GRAY, ColorLookup.colorOf(item))
            val red = potion(item, 0xB02E26)
            val blue = potion(item, 0x3C44AA)
            repeat(3) {
                assertEquals(DyeColor.RED, ColorLookup.colorOf(red))
                assertEquals(DyeColor.BLUE, ColorLookup.colorOf(blue))
                assertEquals(DyeColor.GRAY, ColorLookup.colorOf(item))
                assertEquals(
                    ColorSource(DyeColor.GRAY, ColorSource.Kind.DEFAULT),
                    ColorLookup.resolveSource(BuiltInRegistries.ITEM.getKey(item)),
                )
            }
            red.set(DataComponents.POTION_CONTENTS, blue.get(DataComponents.POTION_CONTENTS))
            assertEquals(DyeColor.BLUE, ColorLookup.colorOf(red))
        }
    }

    @Test
    fun `unrelated items ignore potion contents`() {
        assertEquals(DyeColor.LIGHT_BLUE, ColorLookup.colorOf(potion(Items.DIAMOND, 0xB02E26)))
    }

    @Test
    fun `toml assignments override contents for every potion container`() {
        val path = directory.resolve("potions.toml")
        val previous = ColorOverrides.entries()
        Files.writeString(path, "[overrides]\n" + potionItems.joinToString("\n") { "\"${BuiltInRegistries.ITEM.getKey(it)}\" = \"lime\"" })
        try {
            ColorOverrides.load(path) { true }
            potionItems.forEach { assertEquals(DyeColor.LIME, ColorLookup.colorOf(potion(it, 0xB02E26))) }
        } finally {
            ColorOverrides.applySynced(previous)
        }
    }

    @Test
    fun `curated potion assignments take precedence whenever present`() {
        potionItems.forEach { item ->
            val curated = CuratedColorMap[BuiltInRegistries.ITEM.getKey(item)]
            assertEquals(curated ?: DyeColor.RED, ColorLookup.colorOf(potion(item, 0xB02E26)))
            assertEquals(curated ?: DyeColor.BLUE, ColorLookup.colorOf(potion(item, 0x3C44AA)))
        }
    }

    private fun potion(item: Item, rgb: Int): ItemStack = ItemStack(item).apply {
        set(DataComponents.POTION_CONTENTS, PotionContents(Optional.empty(), Optional.of(rgb), emptyList(), Optional.empty()))
    }

    @TestFactory
    fun `potion contents use perceptual nearest dye with saturation gate`() = listOf(
        "slowness, 8BAFE0, LIGHT_BLUE",
        "turtle_master, 8D82E6, BLUE",
        "water_breathing, 98DAC0, CYAN",
        "poison, 87A363, GREEN",
        "oozing, 99FFA3, LIME",
        "wind_charged, BDC9FF, LIGHT_BLUE",
        "invisibility, F6F6F6, WHITE",
        "weakness, 484D48, GRAY",
        "infested, 8C9B8C, LIGHT_GRAY",
        "healing, F82423, RED",
        "custom_red, B02E26, RED",
        "custom_blue, 3C44AA, BLUE",
        "water, 385DC6, BLUE",
        "mundane, 385DC6, BLUE",
        "thick, 385DC6, BLUE",
        "awkward, 385DC6, BLUE",
        "black_zero_max, 000000, BLACK",
        "below_gate_S_0.195, A1A1C8, LIGHT_GRAY",
        "at_gate_S_0.200, A0A0C8, LIGHT_BLUE",
        "above_gate_S_0.205, 9F9FC8, LIGHT_BLUE",
    ).map { row ->
        val (name, rgb, expected) = row.split(", ")
        dynamicTest("$name #$rgb -> $expected") {
            potionItems.forEach { item ->
                assertEquals(DyeColor.valueOf(expected), ColorLookup.colorOf(potion(item, rgb.toInt(16))), "$name $item #$rgb")
            }
        }
    }

    @Test
    fun `old srgb gray blue tie is chromatic blue in Lab`() {
        // The old sRGB tie at 0x002B72 no longer applies in Lab; all three have S=1.
        assertEquals(DyeColor.BLUE, ColorLookup.colorOf(potion(Items.POTION, 0x002B71)))
        assertEquals(DyeColor.BLUE, ColorLookup.colorOf(potion(Items.POTION, 0x002B72)))
        assertEquals(DyeColor.BLUE, ColorLookup.colorOf(potion(Items.POTION, 0x002B73)))
    }

    @Test
    fun `looks up items block states and item stacks`() {
        assertEquals(DyeColor.BROWN, ColorLookup.colorOf(Items.CRAFTING_TABLE))
        assertEquals(DyeColor.ORANGE, ColorLookup.colorOf(Blocks.ACACIA_LOG.defaultBlockState()))
        assertEquals(DyeColor.LIGHT_BLUE, ColorLookup.colorOf(ItemStack(Items.DIAMOND)))
    }

    @Test
    fun `classifies cherry plants and pink petals as pink`() {
        assertEquals(DyeColor.PINK, ColorLookup.colorOf(Items.CHERRY_LEAVES))
        assertEquals(DyeColor.PINK, ColorLookup.colorOf(Items.CHERRY_SAPLING))
        assertEquals(DyeColor.PINK, ColorLookup.colorOf(Items.PINK_PETALS))
        assertEquals(DyeColor.PINK, ColorLookup.colorOf(Blocks.CHERRY_LEAVES.defaultBlockState()))
        assertEquals(DyeColor.PINK, ColorLookup.colorOf(Blocks.CHERRY_SAPLING.defaultBlockState()))
        assertEquals(DyeColor.PINK, ColorLookup.colorOf(Blocks.POTTED_CHERRY_SAPLING.defaultBlockState()))
        assertEquals(DyeColor.BROWN, ColorLookup.colorOf(Items.CHERRY_LOG))
        assertEquals(DyeColor.BROWN, ColorLookup.colorOf(Items.CHERRY_PLANKS))
    }

    @Test
    fun `lookup is total for the item registry and cache can be invalidated`() {
        BuiltInRegistries.ITEM.forEach { item ->
            assertNotNull(ColorLookup.colorOf(item), BuiltInRegistries.ITEM.getKey(item).toString())
        }

        val before = ColorLookup.colorOf(Items.STONE)
        ColorLookup.invalidateCache()
        assertEquals(before, ColorLookup.colorOf(Items.STONE))
    }
}
