package net.yukulab.colorprogress.color

import net.minecraft.core.Holder
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves colors from user overrides, datapack tags, curated colors, then classification and gray default.
 *
 * Tags are checked in ascending [DyeColor] ordinal order. If multiple tags match, the first
 * color wins and a warning identifies the conflict. Caches are cleared on tag reload and override changes.
 */
object ColorLookup {
    private val logger = LoggerFactory.getLogger(ColorLookup::class.java)
    private val itemCache = ConcurrentHashMap<Identifier, DyeColor>()
    private val blockCache = ConcurrentHashMap<Identifier, DyeColor>()

    fun colorOf(item: Item): DyeColor {
        val id = BuiltInRegistries.ITEM.getKey(item)
        return itemCache.computeIfAbsent(id) {
            resolveSource(id, item.builtInRegistryHolder(), ColorTags.itemTags).first
        }
    }

    fun colorOf(state: BlockState): DyeColor {
        val block = state.block
        val id = BuiltInRegistries.BLOCK.getKey(block)
        return blockCache.computeIfAbsent(id) {
            resolveSource(id, block.builtInRegistryHolder(), ColorTags.blockTags).first
        }
    }

    fun colorOf(stack: ItemStack): DyeColor = colorOf(stack.item)

    fun resolveSource(item: Item): Pair<DyeColor, String> =
        resolveSource(BuiltInRegistries.ITEM.getKey(item), item.builtInRegistryHolder(), ColorTags.itemTags)

    internal fun <T : Any> resolveSource(id: Identifier, holder: Holder<T>, tags: Map<DyeColor, TagKey<T>>): Pair<DyeColor, String> {
        ColorOverrides.colorFor(id)?.let { return it to "override" }
        colorFromTags(id, holder, tags)?.let { return it to "tag" }
        CuratedColorMap[id]?.let { return it to "curated" }
        ColorClassifier.classifyOrNull(id)?.let { return it to "classifier" }
        return DyeColor.GRAY to "default"
    }

    fun invalidateCache() {
        itemCache.clear()
        blockCache.clear()
    }

    private fun <T : Any> colorFromTags(id: Identifier, holder: Holder<T>, tags: Map<DyeColor, TagKey<T>>): DyeColor? = try {
        val matches = tags.entries.sortedBy { it.key.ordinal }.filter { (_, tag) -> holder.`is`(tag) }
        if (matches.size > 1) {
            logger.warn(
                "Color tag conflict for {}: {}; choosing {} by ascending DyeColor ordinal",
                id,
                matches.joinToString { (_, tag) -> tag.location.toString() },
                matches.first().key.getName(),
            )
        }
        matches.firstOrNull()?.key
    } catch (_: IllegalStateException) {
        null
    }
}
