package net.yukulab.colorprogress.registry

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.CreativeModeTabs
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockBehaviour
import net.yukulab.colorprogress.MOD_ID
import net.yukulab.colorprogress.altar.AltarBlock

object ModBlocks {
    private val altarId = Identifier.fromNamespaceAndPath(MOD_ID, "altar")
    private val altarKey = ResourceKey.create(Registries.BLOCK, altarId)
    private val altarItemKey = ResourceKey.create(Registries.ITEM, altarId)

    val ALTAR: Block = Blocks.register(
        altarKey,
        ::AltarBlock,
        BlockBehaviour.Properties.ofLegacyCopy(Blocks.OBSIDIAN),
    )

    val ALTAR_ITEM: Item = Registry.register(
        BuiltInRegistries.ITEM,
        altarItemKey,
        BlockItem(ALTAR, Item.Properties().setId(altarItemKey).useBlockDescriptionPrefix()),
    )

    fun init() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register { output ->
            output.accept(ALTAR_ITEM)
        }
    }
}
