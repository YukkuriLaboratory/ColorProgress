package net.yukulab.colorprogress.color

import net.minecraft.SharedConstants
import net.minecraft.core.Holder
import net.minecraft.core.component.DataComponentMap
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class ColorLookupTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `overrides apply to items and blocks after invalidation and persist through reload`() {
        val path = directory.resolve("color-assignments.toml")
        val id = BuiltInRegistries.ITEM.getKey(Items.STONE)
        val tagged = Holder.Reference.createStandAlone(BuiltInRegistries.ITEM, Items.STONE.builtInRegistryHolder().key())
        val originalTags = emptyList<net.minecraft.tags.TagKey<net.minecraft.world.item.Item>>()
        val bindTags = Holder.Reference::class.java.getDeclaredMethod("bindTags", Collection::class.java)
        bindTags.isAccessible = true
        ColorOverrides.load(path) { true }
        try {
            val original = ColorLookup.colorOf(Items.STONE)
            ColorLookup.colorOf(Blocks.STONE.defaultBlockState())
            ColorOverrides.set(id, DyeColor.PINK, path)
            bindTags.invoke(tagged, listOf(ColorTags.itemTags.getValue(DyeColor.RED)))
            assertEquals(DyeColor.PINK to "override", ColorLookup.resolveSource(id, tagged, ColorTags.itemTags))
            assertEquals(original, ColorLookup.colorOf(Items.STONE))
            ColorLookup.invalidateCache()
            assertEquals(DyeColor.PINK, ColorLookup.colorOf(Items.STONE))
            assertEquals(DyeColor.PINK, ColorLookup.colorOf(Blocks.STONE.defaultBlockState()))
            assertEquals(DyeColor.PINK to "override", ColorLookup.resolveSource(Items.STONE))
            val snapshot = ColorOverrides.entries()
            ColorOverrides.load(path) { true }
            assertEquals(DyeColor.PINK, ColorLookup.colorOf(Items.STONE))
            assertTrue(ColorOverrides.remove(id, path))
            assertFalse(ColorOverrides.remove(id, path))
            assertEquals(DyeColor.RED to "tag", ColorLookup.resolveSource(id, tagged, ColorTags.itemTags))
            bindTags.invoke(tagged, originalTags)
            ColorLookup.invalidateCache()
            assertEquals(original, ColorLookup.colorOf(Items.STONE))
            assertEquals(mapOf(id to DyeColor.PINK), snapshot)
            assertTrue(ColorOverrides.parse(Files.readString(path)).isEmpty())
        } finally {
            bindTags.invoke(tagged, originalTags)
            Files.writeString(path, "[overrides]\n")
            ColorOverrides.load(path) { true }
        }
    }

    @Test
    fun `source distinguishes curated classifier gray classifier and default`() {
        val holder = Items.STONE.builtInRegistryHolder()
        fun source(path: String) = ColorLookup.resolveSource(
            Identifier.fromNamespaceAndPath("minecraft", path),
            holder,
            emptyMap(),
        )
        assertEquals(DyeColor.BROWN to "curated", source("crafting_table"))
        assertEquals(DyeColor.LIGHT_BLUE to "classifier", source("diamond_sword"))
        assertEquals(DyeColor.GRAY to "classifier", source("gray_thing"))
        assertEquals(DyeColor.GRAY to "default", source("unrecognized_thing"))
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
            Items.DIAMOND.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY)
        }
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
    fun `defines one item and block tag for every dye color`() {
        assertEquals(DyeColor.VALUES.toSet(), ColorTags.itemTags.keys)
        assertEquals(DyeColor.VALUES.toSet(), ColorTags.blockTags.keys)
        assertEquals(16, ColorTags.itemTags.values.map { it.location() }.toSet().size)
        assertEquals(16, ColorTags.blockTags.values.map { it.location() }.toSet().size)

        DyeColor.VALUES.forEach { color ->
            val expectedPath = "color/${color.getName()}"
            assertEquals("colorprogress", ColorTags.itemTags.getValue(color).location().namespace)
            assertEquals(expectedPath, ColorTags.itemTags.getValue(color).location().path)
            assertEquals("colorprogress", ColorTags.blockTags.getValue(color).location().namespace)
            assertEquals(expectedPath, ColorTags.blockTags.getValue(color).location().path)
        }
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
