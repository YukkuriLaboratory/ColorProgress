package net.yukulab.colorprogress.registry

import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument
import net.minecraft.world.level.material.MapColor
import net.minecraft.world.level.material.PushReaction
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
        // Gravel-hard (breakable by hand) and dropping itself through data/colorprogress/loot_table/blocks/altar.json;
        // not craftable. One altar item is handed to the first player (StarterAltar);
        // /colorprogress altar place remains for administrators. The map color, sound instrument and immovability keep
        // the previous obsidian-derived look; pistons never move it.
        BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_BLACK)
            .instrument(NoteBlockInstrument.BASEDRUM)
            .pushReaction(PushReaction.IMMOVEABLE)
            .strength(0.6F, 0.6F),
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

    /** Forces the registrations above; the torii portal item is deliberately in no creative tab. */
    fun init() = Unit
}
