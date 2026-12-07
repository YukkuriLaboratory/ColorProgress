package net.yukulab.colorprogress.registry

import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.ItemStack
import net.yukulab.colorprogress.MOD_ID

object ModCreativeTabs {
    val MAIN_KEY: ResourceKey<CreativeModeTab> =
        ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath(MOD_ID, "main"))

    /** Holds only the color shrine and the color brush; the torii portal item is intentionally in no tab. */
    val MAIN: CreativeModeTab = Registry.register(
        BuiltInRegistries.CREATIVE_MODE_TAB,
        MAIN_KEY,
        FabricCreativeModeTab.builder()
            .title(Component.translatable("itemGroup.$MOD_ID.main"))
            .icon { ItemStack(ModItems.COLOR_BRUSH) }
            .displayItems { _, output ->
                output.accept(ModBlocks.ALTAR_ITEM)
                output.accept(ModItems.COLOR_BRUSH)
            }
            .build(),
    )

    fun init() = Unit
}
