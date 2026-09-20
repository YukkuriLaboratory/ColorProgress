package net.yukulab.colorprogress.color

import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves colors from overrides, curated colors, potion contents, then ID classification and gray default.
 */
object ColorLookup {
    private val itemCache = ConcurrentHashMap<Identifier, DyeColor>()
    private val blockCache = ConcurrentHashMap<Identifier, DyeColor>()
    private val potionIds = setOf("potion", "splash_potion", "lingering_potion", "tipped_arrow")
        .map { Identifier.fromNamespaceAndPath("minecraft", it) }.toSet()

    fun colorOf(item: Item): DyeColor {
        val id = BuiltInRegistries.ITEM.getKey(item)
        return itemCache.computeIfAbsent(id) {
            resolveSource(id).color
        }
    }

    fun colorOf(state: BlockState): DyeColor {
        val block = state.block
        val id = BuiltInRegistries.BLOCK.getKey(block)
        return blockCache.computeIfAbsent(id) {
            resolveSource(id).color
        }
    }

    fun colorOf(stack: ItemStack): DyeColor {
        val id = BuiltInRegistries.ITEM.getKey(stack.item)
        if (id !in potionIds) return colorOf(stack.item)
        ColorOverrides.colorFor(id)?.let { return it }
        CuratedColorMap[id]?.let { return it }
        val contents = stack.get(DataComponents.POTION_CONTENTS) ?: return resolveSource(id).color
        return DyeColor.entries.minBy { rgbDistance(contents.color, it.textureDiffuseColor) }
    }

    private fun rgbDistance(first: Int, second: Int): Int {
        val red = (first shr 16 and 0xFF) - (second shr 16 and 0xFF)
        val green = (first shr 8 and 0xFF) - (second shr 8 and 0xFF)
        val blue = (first and 0xFF) - (second and 0xFF)
        return red * red + green * green + blue * blue
    }

    fun resolveSource(id: Identifier): ColorSource {
        ColorOverrides.colorFor(id)?.let { return ColorSource(it, ColorSource.Kind.OVERRIDE) }
        CuratedColorMap[id]?.let { return ColorSource(it, ColorSource.Kind.CURATED) }
        ColorClassifier.classifyOrNull(id)?.let { return ColorSource(it, ColorSource.Kind.CLASSIFIER) }
        return ColorSource(DyeColor.GRAY, ColorSource.Kind.DEFAULT)
    }

    fun invalidateCache() {
        itemCache.clear()
        blockCache.clear()
    }
}

data class ColorSource(val color: DyeColor, val kind: Kind) {
    enum class Kind(val label: String) {
        OVERRIDE("override"),
        CURATED("curated"),
        CLASSIFIER("classifier"),
        DEFAULT("default"),
    }
}
