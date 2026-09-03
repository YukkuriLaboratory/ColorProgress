package net.yukulab.colorprogress.color

import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block

object ColorTags {
    val ITEM_WHITE = itemTag(DyeColor.WHITE)
    val ITEM_ORANGE = itemTag(DyeColor.ORANGE)
    val ITEM_MAGENTA = itemTag(DyeColor.MAGENTA)
    val ITEM_LIGHT_BLUE = itemTag(DyeColor.LIGHT_BLUE)
    val ITEM_YELLOW = itemTag(DyeColor.YELLOW)
    val ITEM_LIME = itemTag(DyeColor.LIME)
    val ITEM_PINK = itemTag(DyeColor.PINK)
    val ITEM_GRAY = itemTag(DyeColor.GRAY)
    val ITEM_LIGHT_GRAY = itemTag(DyeColor.LIGHT_GRAY)
    val ITEM_CYAN = itemTag(DyeColor.CYAN)
    val ITEM_PURPLE = itemTag(DyeColor.PURPLE)
    val ITEM_BLUE = itemTag(DyeColor.BLUE)
    val ITEM_BROWN = itemTag(DyeColor.BROWN)
    val ITEM_GREEN = itemTag(DyeColor.GREEN)
    val ITEM_RED = itemTag(DyeColor.RED)
    val ITEM_BLACK = itemTag(DyeColor.BLACK)

    val BLOCK_WHITE = blockTag(DyeColor.WHITE)
    val BLOCK_ORANGE = blockTag(DyeColor.ORANGE)
    val BLOCK_MAGENTA = blockTag(DyeColor.MAGENTA)
    val BLOCK_LIGHT_BLUE = blockTag(DyeColor.LIGHT_BLUE)
    val BLOCK_YELLOW = blockTag(DyeColor.YELLOW)
    val BLOCK_LIME = blockTag(DyeColor.LIME)
    val BLOCK_PINK = blockTag(DyeColor.PINK)
    val BLOCK_GRAY = blockTag(DyeColor.GRAY)
    val BLOCK_LIGHT_GRAY = blockTag(DyeColor.LIGHT_GRAY)
    val BLOCK_CYAN = blockTag(DyeColor.CYAN)
    val BLOCK_PURPLE = blockTag(DyeColor.PURPLE)
    val BLOCK_BLUE = blockTag(DyeColor.BLUE)
    val BLOCK_BROWN = blockTag(DyeColor.BROWN)
    val BLOCK_GREEN = blockTag(DyeColor.GREEN)
    val BLOCK_RED = blockTag(DyeColor.RED)
    val BLOCK_BLACK = blockTag(DyeColor.BLACK)

    val itemTags: Map<DyeColor, TagKey<Item>> =
        mapOf(
            DyeColor.WHITE to ITEM_WHITE,
            DyeColor.ORANGE to ITEM_ORANGE,
            DyeColor.MAGENTA to ITEM_MAGENTA,
            DyeColor.LIGHT_BLUE to ITEM_LIGHT_BLUE,
            DyeColor.YELLOW to ITEM_YELLOW,
            DyeColor.LIME to ITEM_LIME,
            DyeColor.PINK to ITEM_PINK,
            DyeColor.GRAY to ITEM_GRAY,
            DyeColor.LIGHT_GRAY to ITEM_LIGHT_GRAY,
            DyeColor.CYAN to ITEM_CYAN,
            DyeColor.PURPLE to ITEM_PURPLE,
            DyeColor.BLUE to ITEM_BLUE,
            DyeColor.BROWN to ITEM_BROWN,
            DyeColor.GREEN to ITEM_GREEN,
            DyeColor.RED to ITEM_RED,
            DyeColor.BLACK to ITEM_BLACK,
        )

    val blockTags: Map<DyeColor, TagKey<Block>> =
        mapOf(
            DyeColor.WHITE to BLOCK_WHITE,
            DyeColor.ORANGE to BLOCK_ORANGE,
            DyeColor.MAGENTA to BLOCK_MAGENTA,
            DyeColor.LIGHT_BLUE to BLOCK_LIGHT_BLUE,
            DyeColor.YELLOW to BLOCK_YELLOW,
            DyeColor.LIME to BLOCK_LIME,
            DyeColor.PINK to BLOCK_PINK,
            DyeColor.GRAY to BLOCK_GRAY,
            DyeColor.LIGHT_GRAY to BLOCK_LIGHT_GRAY,
            DyeColor.CYAN to BLOCK_CYAN,
            DyeColor.PURPLE to BLOCK_PURPLE,
            DyeColor.BLUE to BLOCK_BLUE,
            DyeColor.BROWN to BLOCK_BROWN,
            DyeColor.GREEN to BLOCK_GREEN,
            DyeColor.RED to BLOCK_RED,
            DyeColor.BLACK to BLOCK_BLACK,
        )

    private fun itemTag(color: DyeColor): TagKey<Item> = TagKey.create(Registries.ITEM, tagId(color))

    private fun blockTag(color: DyeColor): TagKey<Block> = TagKey.create(Registries.BLOCK, tagId(color))

    private fun tagId(color: DyeColor): Identifier = Identifier.fromNamespaceAndPath("colorprogress", "color/${color.getName()}")
}
