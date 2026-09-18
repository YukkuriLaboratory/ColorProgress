package net.yukulab.colorprogress.registry

import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.Item
import net.yukulab.colorprogress.MOD_ID
import net.yukulab.colorprogress.item.ColorBrushItem

object ModItems {
    private val brushKey = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(MOD_ID, "color_brush"))

    val COLOR_BRUSH: Item = Registry.register(
        BuiltInRegistries.ITEM,
        brushKey,
        ColorBrushItem(Item.Properties().setId(brushKey)),
    )

    fun init() {}
}
