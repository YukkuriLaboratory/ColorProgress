package net.yukulab.colorprogress.color

import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Resolves colors from overrides, curated colors (per block state first), potion contents, then ID classification and gray default.
 */
object ColorLookup {
    // Measured potion contents permit 0.0968 < threshold <= 0.2387.
    // Lab avoids the sRGB squared-distance sink at palette-center LIGHT_GRAY (#9D9D97) for chromatic pastels.
    private const val CHROMATIC_SATURATION = 0.20
    private val chromaticDyes = DyeColor.entries.filterNot {
        it == DyeColor.WHITE || it == DyeColor.LIGHT_GRAY || it == DyeColor.GRAY || it == DyeColor.BLACK
    }
    private val dyeLabs = DyeColor.entries.associateWith { toLab(it.textureDiffuseColor) }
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
        if (ColorOverrides.colorFor(id) == null) CuratedStateColors[id, state]?.let { return it }
        return blockCache.computeIfAbsent(id) {
            resolveSource(id).color
        }
    }

    fun colorOf(stack: ItemStack): DyeColor {
        val id = BuiltInRegistries.ITEM.getKey(stack.item)
        if (!isPotion(id)) return colorOf(stack.item)
        ColorOverrides.colorFor(id)?.let { return it }
        CuratedColorMap[id]?.let { return it }
        val contents = stack.get(DataComponents.POTION_CONTENTS) ?: return resolveSource(id).color
        val rgb = contents.color
        val candidates = if (saturation(rgb) >= CHROMATIC_SATURATION) chromaticDyes else DyeColor.entries
        val lab = toLab(rgb)
        return candidates.minBy { lab.distanceTo(dyeLabs.getValue(it)) }
    }

    fun isPotion(id: Identifier): Boolean = id in potionIds

    private fun saturation(rgb: Int): Double {
        val red = rgb shr 16 and 0xFF
        val green = rgb shr 8 and 0xFF
        val blue = rgb and 0xFF
        val maximum = maxOf(red, green, blue)
        return if (maximum == 0) 0.0 else (maximum - minOf(red, green, blue)).toDouble() / maximum
    }

    private fun toLab(rgb: Int): Lab {
        fun linear(channel: Int): Double {
            val value = channel / 255.0
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        fun f(value: Double): Double {
            val delta = 6.0 / 29.0
            return if (value > delta * delta * delta) cbrt(value) else value / (3 * delta * delta) + 4.0 / 29.0
        }
        val red = linear(rgb shr 16 and 0xFF)
        val green = linear(rgb shr 8 and 0xFF)
        val blue = linear(rgb and 0xFF)
        val x = f((0.4124564 * red + 0.3575761 * green + 0.1804375 * blue) / 0.95047)
        val y = f(0.2126729 * red + 0.7151522 * green + 0.0721750 * blue)
        val z = f((0.0193339 * red + 0.1191920 * green + 0.9503041 * blue) / 1.08883)
        return Lab(116 * y - 16, 500 * (x - y), 200 * (y - z))
    }

    private data class Lab(val lightness: Double, val a: Double, val b: Double) {
        fun distanceTo(other: Lab): Double {
            val dl = lightness - other.lightness
            val da = a - other.a
            val db = b - other.b
            return sqrt(dl * dl + da * da + db * db)
        }
    }

    fun resolveSource(blockOrItemId: Identifier): ColorSource {
        // A wall head drops the head item: resolve it as that item so wall and floor heads share one color.
        val id = EntityColorBindings.colorKey(blockOrItemId)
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
