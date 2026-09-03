package net.yukulab.colorprogress.color

import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor

object CuratedColorMap {
    val colors: Map<Identifier, DyeColor> =
        mapOf(
            minecraftId("crafting_table") to DyeColor.BROWN,
            minecraftId("acacia_log") to DyeColor.ORANGE,
            minecraftId("water") to DyeColor.BLUE,
            minecraftId("water_bucket") to DyeColor.BLUE,
            minecraftId("glass") to DyeColor.WHITE,
            minecraftId("ice") to DyeColor.LIGHT_BLUE,
            minecraftId("packed_ice") to DyeColor.BLUE,
            minecraftId("blue_ice") to DyeColor.BLUE,
            minecraftId("gold_ingot") to DyeColor.YELLOW,
        )

    operator fun get(id: Identifier): DyeColor? = colors[id]

    private fun minecraftId(path: String): Identifier = Identifier.fromNamespaceAndPath("minecraft", path)
}
