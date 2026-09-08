package net.yukulab.colorprogress.color

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves colors from user overrides, curated colors, then classification and gray default.
 */
object ColorLookup {
    private val itemCache = ConcurrentHashMap<Identifier, DyeColor>()
    private val blockCache = ConcurrentHashMap<Identifier, DyeColor>()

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

    fun colorOf(stack: ItemStack): DyeColor = colorOf(stack.item)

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
