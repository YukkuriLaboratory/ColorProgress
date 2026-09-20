package net.yukulab.colorprogress.client.screen

import net.minecraft.SharedConstants
import net.minecraft.core.component.DataComponentMap
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class AltarScreenTooltipTest {
    @Test
    fun `offered tooltip lists every item newest first without truncation`() {
        val offered = itemPaths.map { Identifier.parse("minecraft:$it") }

        val lines = AltarScreen.offeredTooltipLines(offered)

        assertEquals(
            listOf(
                "block.minecraft.white_concrete",
                "block.minecraft.white_terracotta",
                "block.minecraft.calcite",
                "block.minecraft.diorite",
                "block.minecraft.bone_block",
                "block.minecraft.iron_block",
                "block.minecraft.quartz_block",
                "block.minecraft.white_wool",
                "block.minecraft.snow_block",
            ).map { Component.translatable(it) },
            lines,
        )
    }

    @Test
    fun `offered tooltip shows empty message when nothing is offered`() {
        assertEquals(
            listOf(Component.translatable("screen.colorprogress.altar.no_offered_items")),
            AltarScreen.offeredTooltipLines(emptyList()),
        )
    }

    companion object {
        private val itemPaths = listOf(
            "snow_block", "white_wool", "quartz_block", "iron_block", "bone_block",
            "diorite", "calcite", "white_terracotta", "white_concrete",
        )

        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
            itemPaths.forEach { path ->
                BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:$path"))
                    .builtInRegistryHolder().bindComponents(
                        DataComponentMap.builder()
                            .set(DataComponents.ITEM_NAME, Component.translatable("block.minecraft.$path"))
                            .build(),
                    )
            }
        }
    }
}
