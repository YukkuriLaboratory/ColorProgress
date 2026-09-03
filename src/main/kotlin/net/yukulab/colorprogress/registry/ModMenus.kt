package net.yukulab.colorprogress.registry

import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.flag.FeatureFlags
import net.minecraft.world.inventory.MenuType
import net.yukulab.colorprogress.MOD_ID
import net.yukulab.colorprogress.altar.AltarMenu

object ModMenus {
    val ALTAR: MenuType<AltarMenu> = Registry.register(
        BuiltInRegistries.MENU,
        Identifier.fromNamespaceAndPath(MOD_ID, "altar"),
        MenuType(::AltarMenu, FeatureFlags.VANILLA_SET),
    )

    fun init() = Unit
}
