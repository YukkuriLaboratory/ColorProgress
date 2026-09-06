package net.yukulab.colorprogress.color

import net.minecraft.SharedConstants
import net.minecraft.core.component.DataComponentMap
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class ColorLookupTest {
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
