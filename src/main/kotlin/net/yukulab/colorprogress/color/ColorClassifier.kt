package net.yukulab.colorprogress.color

import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor

object ColorClassifier {
    private val multiWordColors =
        listOf(
            listOf("light", "blue") to DyeColor.LIGHT_BLUE,
            listOf("light", "gray") to DyeColor.LIGHT_GRAY,
        )

    private val singleWordColors =
        DyeColor.VALUES
            .filterNot { it == DyeColor.LIGHT_BLUE || it == DyeColor.LIGHT_GRAY }
            .associateBy(DyeColor::getName)

    fun classify(id: Identifier): DyeColor = classifyOrNull(id) ?: DyeColor.GRAY

    internal fun classifyOrNull(id: Identifier): DyeColor? {
        CuratedColorMap[id]?.let { return it }

        val tokens = id.path.split('_')
        multiWordColors.firstOrNull { (sequence) -> tokens.containsSequence(sequence) }?.let { return it.second }
        tokens.firstNotNullOfOrNull(singleWordColors::get)?.let { return it }

        return classifyMaterial(id.path)
    }

    private fun classifyMaterial(path: String): DyeColor? = when {
        path.containsAny("diamond") -> DyeColor.LIGHT_BLUE

        path.containsAny("emerald") -> DyeColor.GREEN

        path.containsAny("lapis_ore", "lazuli") -> DyeColor.BLUE

        path.containsAny("coal") -> DyeColor.BLACK

        path.containsAny("iron") -> DyeColor.LIGHT_GRAY

        path.containsAny("gold", "golden", "gilded") -> DyeColor.YELLOW

        path.containsAny("copper") -> DyeColor.ORANGE

        path.containsAny("packed_ice", "blue_ice") -> DyeColor.BLUE

        path == "ice" || path.endsWith("_ice") -> DyeColor.LIGHT_BLUE

        path.containsAny("water", "lapis") -> DyeColor.BLUE

        path.containsAny("glass", "quartz", "snow") -> DyeColor.WHITE

        path.containsAny(
            "grass",
            "leaves",
            "vine",
            "moss",
            "cactus",
            "kelp",
            "seagrass",
            "bamboo",
            "melon",
            "slime",
        ) -> DyeColor.GREEN

        path.containsAny("sand", "sandstone", "hay", "end_stone") -> DyeColor.YELLOW

        path.containsAny("netherrack", "tnt", "red_mushroom", "redstone") -> DyeColor.RED

        path.containsAny("obsidian", "ancient_debris", "netherite") -> DyeColor.BLACK

        path.containsAny("amethyst", "purpur") -> DyeColor.PURPLE

        path.containsAny("prismarine") -> DyeColor.CYAN

        path.containsAny(
            "log",
            "planks",
            "stem",
            "wood",
            "hyphae",
            "bamboo_block",
            "crafting_table",
            "note_block",
            "jukebox",
            "composter",
            "chest",
            "barrel",
            "bookshelf",
            "ladder",
        ) -> DyeColor.BROWN

        path.containsAny("stone", "cobble", "ore", "deepslate", "granite", "diorite", "andesite", "gravel") ->
            DyeColor.GRAY

        else -> null
    }

    private fun String.containsAny(vararg terms: String): Boolean = terms.any(::contains)

    private fun List<String>.containsSequence(sequence: List<String>): Boolean = windowed(sequence.size).any { it == sequence }
}
