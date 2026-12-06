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
import net.yukulab.colorprogress.altar.AltarBlockItem
import net.yukulab.colorprogress.portal.ToriiPortalBlock

object ModBlocks {
    private val altarId = Identifier.fromNamespaceAndPath(MOD_ID, "altar")
    private val altarKey = ResourceKey.create(Registries.BLOCK, altarId)
    private val altarItemKey = ResourceKey.create(Registries.ITEM, altarId)

    val ALTAR: Block = Blocks.register(
        altarKey,
        ::AltarBlock,
        // Bedrock-like unbreakable; not craftable/lootable. One altar item is handed to the first player (StarterAltar);
        // /colorprogress altar place remains for administrators.
        BlockBehaviour.Properties.ofLegacyCopy(Blocks.OBSIDIAN)
            .strength(-1.0F, 3600000.0F)
            .noLootTable(),
    )

    val ALTAR_ITEM: Item = Registry.register(
        BuiltInRegistries.ITEM,
        altarItemKey,
        AltarBlockItem(ALTAR as AltarBlock, Item.Properties().setId(altarItemKey).useBlockDescriptionPrefix()),
    )

    private val portalId = Identifier.fromNamespaceAndPath(MOD_ID, "torii_portal")
    private val portalKey = ResourceKey.create(Registries.BLOCK, portalId)
    private val portalItemKey = ResourceKey.create(Registries.ITEM, portalId)

    val TORII_PORTAL: Block = Blocks.register(
        portalKey,
        ::ToriiPortalBlock,
        BlockBehaviour.Properties.ofLegacyCopy(Blocks.OBSIDIAN).noCollision().noOcclusion().noLootTable(),
    )

    val TORII_PORTAL_ITEM: Item = Registry.register(
        BuiltInRegistries.ITEM,
        portalItemKey,
        BlockItem(TORII_PORTAL, Item.Properties().setId(portalItemKey).useBlockDescriptionPrefix()),
    )

    fun init() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register { entries ->
            entries.accept(TORII_PORTAL_ITEM)
        }
    }
}
