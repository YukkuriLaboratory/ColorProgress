package net.yukulab.colorprogress.iris

import net.minecraft.SharedConstants
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.BoatItem
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.color.ColorClassifier
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.color.ColorSource
import net.yukulab.colorprogress.color.CuratedColorMap
import net.yukulab.colorprogress.color.EntityColorBindings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class ShaderPropertiesContentTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `block entries match default classification when overrides are empty`() {
        // Given
        assertTrue(ColorOverrides.entries().isEmpty())
        val expected = expectedBlockEntries()
        // When
        val actual = blockPropertyEntries()
        // Then
        assertEquals(expected, actual)
        assertEquals(DyeColor.entries.toSet(), actual.values.toSet())
        assertEquals(DyeColor.ORANGE, actual[Identifier.withDefaultNamespace("copper_block")])
        assertEquals(DyeColor.BROWN, actual[Identifier.withDefaultNamespace("dirt")])
        assertEquals(DyeColor.BROWN, actual[Identifier.withDefaultNamespace("oak_planks")])
        // The end portal and gateway are curated BLACK but live on ids of their own.
        assertTrue(actual.keys.none { it in END_SURFACE_BLOCK_IDS })
        assertEquals(END_SURFACE_BLOCK_IDS.associateWith { DyeColor.BLACK }, endSurfacePropertyEntries())
    }

    @Test
    fun `item entries match default classification when overrides are empty`() {
        // Given
        assertTrue(ColorOverrides.entries().isEmpty())
        val expected = expectedEntries(BuiltInRegistries.ITEM.keySet())
        // When
        val actual = itemPropertyEntries()
        // Then
        assertEquals(expected, actual)
        assertEquals(DyeColor.entries.toSet(), actual.values.toSet())
    }

    @Test
    fun `block file partitions identifiers when rendered from the registry`() {
        // Given
        val vines = listOf("cave_vines", "cave_vines_plant").map(Identifier::withDefaultNamespace).toSet()
        val expected = (expectedBlockEntries().keys - vines).map(Identifier::toString).toSet() +
            vines.flatMap { listOf("$it:berries=true", "$it:berries=false") } +
            "colorprogress:altar" +
            END_SURFACE_BLOCK_IDS.map(Identifier::toString)
        // When
        val content = renderBlockPropertiesFile()
        // Then
        assertTrue(content.lines().contains("block.10001=colorprogress:altar"))
        assertTrue(content.lines().contains("layer.cutout=colorprogress:altar"))
        val lines = content.lines().filter { it.startsWith("block.") }
        val identifiers = lines.flatMap { it.substringAfter('=').split(' ') }
        // The altar, the 16 colors and one line each for the end portal and the end gateway.
        assertEquals(19, lines.size)
        assertEquals(expected, identifiers.toSet())
        assertEquals(identifiers.size, identifiers.toSet().size)
    }

    @Test
    fun `end portal and gateway are written on their own ids and follow an override`() {
        // Given
        val portal = Identifier.withDefaultNamespace("end_portal")
        val gateway = Identifier.withDefaultNamespace("end_gateway")
        assertTrue(ColorOverrides.entries().isEmpty())
        fun lineOf(content: String, block: Identifier) =
            content.lines().single { it.startsWith("block.") && block.toString() in it.substringAfter('=').split(' ') }

        // When
        val curated = renderBlockPropertiesFile()
        ColorOverrides.set(portal, DyeColor.RED, directory.resolve("overrides.toml"))
        ColorOverrides.set(gateway, DyeColor.WHITE, directory.resolve("overrides.toml"))
        val overridden = try {
            renderBlockPropertiesFile()
        } finally {
            ColorOverrides.applySynced(emptyMap())
            ColorLookup.invalidateCache()
        }

        // Then
        assertEquals("block.50015=minecraft:end_portal", lineOf(curated, portal))
        assertEquals("block.50115=minecraft:end_gateway", lineOf(curated, gateway))
        assertEquals("block.50014=minecraft:end_portal", lineOf(overridden, portal))
        assertEquals("block.50100=minecraft:end_gateway", lineOf(overridden, gateway))
        assertTrue(overridden.lines().none { it.startsWith("block.2") && ("minecraft:end_portal" in it || "minecraft:end_gateway" in it) })
    }

    @Test
    fun `item file partitions identifiers when rendered from the registry`() {
        // Given
        val expected = expectedEntries(BuiltInRegistries.ITEM.keySet()).keys.map(Identifier::toString).toSet()
        // When
        val content = renderItemPropertiesFile()
        // Then
        val lines = content.lines().filter(String::isNotEmpty)
        val identifiers = lines.flatMap { it.substringAfter('=').split(' ') }
        assertEquals(16, lines.size)
        assertEquals(expected, identifiers.toSet())
        assertEquals(identifiers.size, identifiers.toSet().size)
    }

    @Test
    fun `default block item override is included in both shader property files`() {
        // Given
        val soulCampfire = Identifier.withDefaultNamespace("soul_campfire")
        assertEquals(DyeColor.GRAY, ColorLookup.resolveSource(soulCampfire).color)
        ColorOverrides.set(soulCampfire, DyeColor.GREEN, directory.resolve("overrides.toml"))
        try {
            // When
            val blockEntries = blockPropertyEntries()
            val itemEntries = itemPropertyEntries()
            val blockContent = renderBlockPropertiesFile()
            val itemContent = renderItemPropertiesFile()

            // Then
            assertEquals(DyeColor.GREEN, blockEntries[soulCampfire])
            assertEquals(DyeColor.GREEN, itemEntries[soulCampfire])
            assertTrue(
                blockContent.lineSequence().any {
                    it.startsWith("block.20013=") && it.contains(soulCampfire.toString())
                },
            )
            assertTrue(
                itemContent.lineSequence().any {
                    it.startsWith("item.20013=") && it.contains(soulCampfire.toString())
                },
            )
        } finally {
            ColorOverrides.remove(soulCampfire, directory.resolve("overrides.toml"))
            ColorOverrides.applySynced(emptyMap())
            ColorLookup.invalidateCache()
        }
    }

    @Test
    fun `glow berry vines are split by berries state in the block file`() {
        // Given
        assertTrue(ColorOverrides.entries().isEmpty())
        // When
        val lines = renderBlockPropertiesFile().lines()

        // Then
        fun lineOf(entry: String) = lines.single { it.startsWith("block.") && entry in it.substringAfter('=').split(' ') }
        for (vine in listOf("minecraft:cave_vines", "minecraft:cave_vines_plant")) {
            assertTrue(lineOf("$vine:berries=true").startsWith("block.${colorId(DyeColor.ORANGE)}="), vine)
            assertTrue(lineOf("$vine:berries=false").startsWith("block.${colorId(DyeColor.LIME)}="), vine)
            assertTrue(lines.none { vine in it.substringAfter('=').split(' ') }, "$vine has no plain entry")
        }
    }

    @Test
    fun `block-only identifiers are assignable and an override replaces the berries split`() {
        // Given
        val path = directory.resolve("overrides.toml")
        val vinesPlant = Identifier.withDefaultNamespace("cave_vines_plant")
        val tallSeagrass = Identifier.withDefaultNamespace("tall_seagrass")
        Files.writeString(
            path,
            "[overrides]\n\"$vinesPlant\" = \"purple\"\n\"$tallSeagrass\" = \"red\"\n",
        )
        try {
            // When
            ColorOverrides.load(path, ColorOverrides::isKnown)
            val lines = renderBlockPropertiesFile().lines()
            fun onLine(color: DyeColor, entry: String) =
                lines.any { it.startsWith("block.${colorId(color)}=") && entry in it.substringAfter('=').split(' ') }
            // Then
            assertEquals(mapOf(vinesPlant to DyeColor.PURPLE, tallSeagrass to DyeColor.RED), ColorOverrides.entries())
            assertTrue(onLine(DyeColor.PURPLE, "$vinesPlant"))
            assertTrue(lines.none { "$vinesPlant:berries" in it })
            assertTrue(onLine(DyeColor.RED, "$tallSeagrass"))
            assertTrue(onLine(DyeColor.ORANGE, "minecraft:cave_vines:berries=true"))
        } finally {
            ColorOverrides.applySynced(emptyMap())
            ColorLookup.invalidateCache()
        }
    }

    @Test
    fun `boat entities take the dye of their boat item for every boat and raft`() {
        // Given
        assertTrue(ColorOverrides.entries().isEmpty())
        val boats = listOf("birch_boat", "birch_chest_boat", "oak_boat", "spruce_chest_boat", "bamboo_raft", "bamboo_chest_raft")
            .map(Identifier::withDefaultNamespace)
        // When
        val actual = boatEntityPropertyEntries()
        val content = renderEntityPropertiesFile()
        // Then
        for (boat in boats) {
            assertTrue(BuiltInRegistries.ENTITY_TYPE.containsKey(boat), "$boat is an entity type")
            assertEquals(ColorLookup.colorOf(BuiltInRegistries.ITEM.getValue(boat)), actual[boat], "$boat")
        }
        assertEquals(DyeColor.BROWN, actual[Identifier.withDefaultNamespace("birch_boat")])
        assertEquals(DyeColor.GREEN, actual[Identifier.withDefaultNamespace("bamboo_raft")])
        assertTrue(
            content.lineSequence().any {
                it.startsWith("entity.${entityColorId(DyeColor.BROWN)}=") && it.contains("minecraft:birch_boat")
            },
        )
        assertTrue(content.lines().contains("entity.30003=minecraft:chicken"))
        val identifiers = content.lines().filter { it.startsWith("entity.4") }.flatMap { it.substringAfter('=').split(' ') }
        assertEquals(identifiers.size, identifiers.toSet().size)
    }

    @Test
    fun `boat entity entries cover every registered boat item including the gray default`() {
        // Given
        assertTrue(ColorOverrides.entries().isEmpty())
        val boatItems = BuiltInRegistries.ITEM.keySet()
            .filter { BuiltInRegistries.ITEM.getValue(it) is BoatItem }
            .toSet()
        // When
        val actual = boatEntityPropertyEntries()
        val content = renderEntityPropertiesFile()
        // Then
        assertEquals(boatItems, actual.keys)
        assertTrue(boatItems.size >= 22, "expected every boat, chest boat and raft, got ${boatItems.size}")
        for (boat in boatItems) {
            assertEquals(ColorLookup.colorOf(BuiltInRegistries.ITEM.getValue(boat)), actual[boat], "$boat")
        }
        val poplarBoat = Identifier.withDefaultNamespace("poplar_boat")
        assertEquals(ColorSource.Kind.DEFAULT, ColorLookup.resolveSource(poplarBoat).kind)
        assertEquals(DyeColor.GRAY, actual[poplarBoat])
        assertTrue(
            content.lineSequence().any {
                it.startsWith("entity.${entityColorId(DyeColor.GRAY)}=") &&
                    it.substringAfter('=').split(' ').contains(poplarBoat.toString())
            },
        )
        val identifiers = content.lines().filter { it.startsWith("entity.4") }.flatMap { it.substringAfter('=').split(' ') }
        assertEquals(
            boatItems.map(Identifier::toString).toSet() + EntityColorBindings.wholeEntity.keys.map(Identifier::toString),
            identifiers.toSet(),
        )
    }

    @Test
    fun `boat entity returns to its default color when the override is removed`() {
        // Given
        val poplarBoat = Identifier.withDefaultNamespace("poplar_boat")
        ColorOverrides.set(poplarBoat, DyeColor.YELLOW, directory.resolve("overrides.toml"))
        try {
            assertEquals(DyeColor.YELLOW, boatEntityPropertyEntries()[poplarBoat])
            // When
            ColorOverrides.remove(poplarBoat, directory.resolve("overrides.toml"))
            ColorLookup.invalidateCache()
            // Then
            assertEquals(DyeColor.GRAY, boatEntityPropertyEntries()[poplarBoat])
        } finally {
            ColorOverrides.applySynced(emptyMap())
            ColorLookup.invalidateCache()
        }
    }

    @Test
    fun `boat entity override follows the boat item override`() {
        // Given
        val birchBoat = Identifier.withDefaultNamespace("birch_boat")
        assertEquals(DyeColor.BROWN, boatEntityPropertyEntries()[birchBoat])
        ColorOverrides.set(birchBoat, DyeColor.YELLOW, directory.resolve("overrides.toml"))
        try {
            // When
            val entries = boatEntityPropertyEntries()
            val content = renderEntityPropertiesFile()
            // Then
            assertEquals(DyeColor.YELLOW, entries[birchBoat])
            assertEquals(DyeColor.BROWN, entries[Identifier.withDefaultNamespace("birch_chest_boat")])
            assertTrue(
                content.lineSequence().any {
                    it.startsWith("entity.${entityColorId(DyeColor.YELLOW)}=") && it.contains(birchBoat.toString())
                },
            )
            assertTrue(
                content.lineSequence().none {
                    it.startsWith("entity.${entityColorId(DyeColor.BROWN)}=") &&
                        it.substringAfter('=').split(' ').contains(birchBoat.toString())
                },
            )
        } finally {
            ColorOverrides.remove(birchBoat, directory.resolve("overrides.toml"))
            ColorOverrides.applySynced(emptyMap())
            ColorLookup.invalidateCache()
        }
    }

    // Placed heads are always emitted, with the gray default when nothing classifies them.
    private fun expectedBlockEntries(): Map<Identifier, DyeColor> =
        expectedEntries(BuiltInRegistries.BLOCK.keySet() - END_SURFACE_BLOCK_IDS) +
            EntityColorBindings.headBlocks.associateWith { ColorLookup.resolveSource(it).color }

    private fun expectedEntries(ids: Set<Identifier>): Map<Identifier, DyeColor> = ids
        .filter { it.namespace == "minecraft" }
        .mapNotNull { id -> (CuratedColorMap[id] ?: ColorClassifier.classifyOrNull(id))?.let { id to it } }
        .toMap()

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}
