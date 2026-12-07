package net.yukulab.colorprogress.color

import net.minecraft.SharedConstants
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.ModConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

/**
 * The public release ships the owner's `color-assignments.toml` as built-in curated colors. The fixture
 * `src/test/resources/color-assignments.toml` is that file exactly as delivered (657 keys, typos included);
 * the correction and exclusion tables below are the only deviations, so every other key is checked as written.
 */
class PublicColorAssignmentsTest {
    @Test
    fun `the delivered file has 657 keys and the corrections and exclusions leave 648 valid ids`() {
        assertEquals(657, delivered.size, "keys of the delivered file")
        assertEquals(648, valid.size)
        assertEquals(10, excluded.size + correctedAway.size - 1, "10 unknown ids; the potion is excluded for another reason")
        for (id in valid.keys) {
            assertTrue(known(id), "$id is an item or a block of this version")
        }
        for (id in unknownIds) {
            assertTrue(!known(Identifier.withDefaultNamespace(id)), "$id does not exist, so it is not adopted")
        }
    }

    @Test
    fun `every valid delivered assignment is a curated color with the delivered dye`() {
        val wrong = valid.mapNotNull { (id, dye) ->
            val source = ColorLookup.resolveSource(id)
            if (source != ColorSource(dye, ColorSource.Kind.CURATED)) "$id: expected $dye curated, got $source" else null
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `the corrections adopt the intended id and the exclusions stay out of the map`() {
        assertEquals(DyeColor.CYAN, CuratedColorMap[Identifier.withDefaultNamespace("disc_fragment_5")])
        assertEquals(DyeColor.LIGHT_GRAY, CuratedColorMap[Identifier.withDefaultNamespace("oxeye_daisy")])
        assertEquals(DyeColor.RED, CuratedColorMap[Identifier.withDefaultNamespace("enchanting_table")])
        for (id in excluded + correctedAway) {
            assertEquals(null, CuratedColorMap[Identifier.withDefaultNamespace(id)], "$id is not curated")
        }
        // The potion keeps its content-based color: it is not assigned.
        assertEquals(null, CuratedColorMap[Identifier.withDefaultNamespace("potion")])
    }

    @Test
    fun `an override wins over the new default and falls back to it when removed`() {
        val id = Identifier.withDefaultNamespace("cherry_log")
        assertEquals(DyeColor.PINK, ColorLookup.colorOf(BuiltInRegistries.ITEM.getValue(id)))
        ColorOverrides.applySynced(mapOf(id to DyeColor.LIME))
        ColorLookup.invalidateCache()
        try {
            assertEquals(ColorSource(DyeColor.LIME, ColorSource.Kind.OVERRIDE), ColorLookup.resolveSource(id))
            assertEquals(DyeColor.LIME, ColorLookup.colorOf(BuiltInRegistries.ITEM.getValue(id)))
        } finally {
            ColorOverrides.applySynced(emptyMap())
            ColorLookup.invalidateCache()
        }
        assertEquals(ColorSource(DyeColor.PINK, ColorSource.Kind.CURATED), ColorLookup.resolveSource(id))
    }

    @Test
    fun `glow berries do not split by the berries state any more`() {
        assertTrue(CuratedStateColors.variants.isEmpty())
        for (id in listOf("cave_vines", "cave_vines_plant")) {
            assertEquals(DyeColor.ORANGE, ColorLookup.resolveSource(Identifier.withDefaultNamespace(id)).color, id)
        }
    }

    @Test
    fun `every color has at least as many distinct item ids as its required type count`() {
        val config = ModConfig()
        val counts = DyeColor.entries.associateWith { color ->
            BuiltInRegistries.ITEM.keySet().count { ColorLookup.colorOf(BuiltInRegistries.ITEM.getValue(it)) == color }
        }
        println(
            "distinct ITEM ids per color: " +
                counts.entries.joinToString { "${it.key.getName()}=${it.value}/${config.requiredTypesFor(it.key)}" },
        )
        val short = DyeColor.entries.filter { counts.getValue(it) < config.requiredTypesFor(it) }
        assertEquals(
            emptyList<DyeColor>(),
            short,
            "colors that cannot be completed: ${short.map {
                "${it.getName()} ${counts[it]}<${config.requiredTypesFor(it)}"
            }}",
        )
    }

    private fun known(id: Identifier) = BuiltInRegistries.ITEM.containsKey(id) || BuiltInRegistries.BLOCK.containsKey(id)

    companion object {
        /** Ids the delivered file got wrong and that were adopted under the intended id instead (see [valid]). */
        private val correctedAway = listOf("disc_flagment_5", "disk_fragment_5", "oxeye_daisyu", "encganting_table")

        /** Unknown ids without an unambiguous intent, plus the potion (its color comes from its contents). */
        private val excluded = listOf(
            "bamboo_log",
            "bamboo_wood",
            "crimson_boat",
            "crimson_chest_boat",
            "warped_boat",
            "warped_chest_boat",
            "potion",
        )

        private val unknownIds = correctedAway + excluded.filter { it != "potion" }

        /** `disc_flagment_5` and `disk_fragment_5` both mean `disc_fragment_5`; `oxeye_daisyu` is `oxeye_daisy`. */
        private val corrections = mapOf(
            "disc_flagment_5" to "disc_fragment_5",
            "disk_fragment_5" to "disc_fragment_5",
            "oxeye_daisyu" to "oxeye_daisy",
        )

        /** The key `enchanting_table = red` is right; its `encganting_table = black` duplicate is the typo. */
        private val dropped = setOf("encganting_table")

        val delivered: List<Pair<String, DyeColor?>> by lazy {
            val text = checkNotNull(PublicColorAssignmentsTest::class.java.classLoader.getResourceAsStream("color-assignments.toml")) {
                "color-assignments.toml fixture"
            }.reader().readText()
            val line = Regex("""^\s*"minecraft:([a-z0-9_/.]+)"\s*=\s*"([a-z_]*)"\s*$""")
            text.lines().mapNotNull { raw ->
                line.matchEntire(raw)?.let { match ->
                    val name = match.groupValues[2]
                    match.groupValues[1] to DyeColor.entries.firstOrNull { it.getName() == name }
                }
            }
        }

        val valid: Map<Identifier, DyeColor> by lazy {
            val result = linkedMapOf<Identifier, DyeColor>()
            for ((path, dye) in delivered) {
                if (path in dropped || path in excluded || dye == null) continue
                val id = Identifier.withDefaultNamespace(corrections[path] ?: path)
                val previous = result.put(id, dye)
                check(previous == null || previous == dye) { "$id assigned twice: $previous and $dye" }
            }
            result
        }

        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}
