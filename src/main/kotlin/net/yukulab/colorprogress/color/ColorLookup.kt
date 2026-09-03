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
import java.util.concurrent.ConcurrentHashMap

object ColorLookup {
    private val itemCache = ConcurrentHashMap<Identifier, DyeColor>()
    private val blockCache = ConcurrentHashMap<Identifier, DyeColor>()

    fun colorOf(item: Item): DyeColor {
        val id = BuiltInRegistries.ITEM.getKey(item)
        return itemCache.computeIfAbsent(id) {
            colorFromTags(item.builtInRegistryHolder(), ColorTags.itemTags)
                ?: ColorClassifier.classify(id)
        }
    }

    fun colorOf(state: BlockState): DyeColor {
        val block = state.block
        val id = BuiltInRegistries.BLOCK.getKey(block)
        return blockCache.computeIfAbsent(id) {
            colorFromTags(block.builtInRegistryHolder(), ColorTags.blockTags)
                ?: ColorClassifier.classify(id)
        }
    }

    fun colorOf(stack: ItemStack): DyeColor = colorOf(stack.item)

    fun invalidateCache() {
        itemCache.clear()
        blockCache.clear()
    }

    private fun <T : Any> colorFromTags(holder: Holder<T>, tags: Map<DyeColor, TagKey<T>>): DyeColor? = try {
        tags.entries.firstOrNull { (_, tag) -> holder.`is`(tag) }?.key
    } catch (_: IllegalStateException) {
        null
    }
}
