package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings

class ToriiStructureLoadGameTest {
    @GameTest
    fun toriiStructureLoadsAndPlaces(helper: GameTestHelper) {
        val level = helper.level
        val template = level.server.structureTemplateManager
            .get(Identifier.fromNamespaceAndPath("colorprogress", "torii"))
            .orElseThrow { AssertionError("torii structure failed to load (NBT schema regression)") }

        helper.assertTrue(template.size.x > 0 && template.size.y > 0 && template.size.z > 0, "torii has non-empty volume")

        val reference = BlockPos.ZERO
        val settings = StructurePlaceSettings()
        val expected = listOf(
            "red_concrete" to Blocks.CONCRETE.pick(DyeColor.RED),
            "red_concrete_stairs" to Blocks.CONCRETE_STAIRS.pick(DyeColor.RED),
            "black_concrete" to Blocks.CONCRETE.pick(DyeColor.BLACK),
            "black_concrete_slab" to Blocks.CONCRETE_SLAB.pick(DyeColor.BLACK),
            "chiseled_stone_bricks" to Blocks.CHISELED_STONE_BRICKS,
            "polished_andesite" to Blocks.POLISHED_ANDESITE,
        )
        for ((name, block) in expected) {
            helper.assertTrue(
                template.filterBlocks(reference, settings, block).isNotEmpty(),
                "torii palette must contain $name",
            )
        }

        val placed = template.placeInWorld(level, helper.absolutePos(reference), reference, settings, level.random, 3)
        helper.assertTrue(placed, "torii placed into world")
        helper.succeed()
    }
}
