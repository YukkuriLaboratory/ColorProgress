package net.yukulab.colorprogress.iris

import net.minecraft.SharedConstants
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.client.compat.LeashShaderMarker
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.color.ColorSource
import net.yukulab.colorprogress.color.EntityColorBindings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class EntityColorBindingTest {
    @TempDir
    lateinit var directory: Path

    @AfterEach
    fun resetOverrides() {
        ColorOverrides.applySynced(emptyMap())
        ColorLookup.invalidateCache()
    }

    private fun id(path: String) = Identifier.withDefaultNamespace(path)

    private fun entityLines(content: String) = content.lines().filter { it.startsWith("entity.4") }

    private fun entityIdentifiers(content: String) = entityLines(content).flatMap { it.substringAfter('=').split(' ') }

    private fun dyeOfEntity(content: String, entity: Identifier): DyeColor? = entityLines(content)
        .firstOrNull { entity.toString() in it.substringAfter('=').split(' ') }
        ?.let { line -> DyeColor.entries.first { entityColorId(it) == line.substringBefore('=').removePrefix("entity.").toInt() } }

    @Test
    fun `every bound item exists and every bound entity type exists except the Iris crystal beam`() {
        // Given
        val bindings = EntityColorBindings.wholeEntity + EntityColorBindings.bodyOnly
        // Then
        for ((entity, item) in bindings) {
            assertTrue(BuiltInRegistries.ITEM.containsKey(item), "$item is an item")
            if (entity == EntityColorBindings.END_CRYSTAL_BEAM) {
                assertFalse(BuiltInRegistries.ENTITY_TYPE.containsKey(entity))
            } else {
                assertTrue(BuiltInRegistries.ENTITY_TYPE.containsKey(entity), "$entity is an entity type")
            }
        }
        assertTrue(BuiltInRegistries.ITEM.containsKey(EntityColorBindings.LEASH_ITEM))
        assertEquals(id("lead"), EntityColorBindings.wholeEntity.getValue(id("leash_knot")))
        assertEquals(id("end_crystal"), EntityColorBindings.wholeEntity.getValue(EntityColorBindings.END_CRYSTAL_BEAM))
    }

    @Test
    fun `every whole entity binding is written with its item color and without duplicates`() {
        // Given
        assertTrue(ColorOverrides.entries().isEmpty())
        // When
        val content = renderEntityPropertiesFile()
        // Then
        for ((entity, item) in EntityColorBindings.wholeEntity) {
            assertEquals(ColorLookup.colorOf(BuiltInRegistries.ITEM.getValue(item)), dyeOfEntity(content, entity), "$entity follows $item")
        }
        for ((entity, dye) in EntityColorBindings.fixedColorEntities) {
            assertEquals(dye, dyeOfEntity(content, entity), "$entity is drawn in one fixed dye")
        }
        assertEquals(DyeColor.PURPLE, dyeOfEntity(content, id("shulker")))
        assertEquals(DyeColor.YELLOW, dyeOfEntity(content, id("sulfur_cube")))
        assertTrue(content.lines().contains("entity.30003=minecraft:chicken"))
        val identifiers = entityIdentifiers(content)
        assertEquals(identifiers.size, identifiers.toSet().size)
        assertTrue(identifiers.containsAll(EntityColorBindings.wholeEntity.keys.map(Identifier::toString)))
    }

    @Test
    fun `entities with a bucket item are independent of the bucket`() {
        // Given
        ColorOverrides.set(id("cod"), DyeColor.RED, directory.resolve("overrides.toml"))
        ColorOverrides.set(id("salmon_bucket"), DyeColor.BLUE, directory.resolve("overrides.toml"))
        // When
        val entries = entityPropertyEntries()
        // Then
        assertEquals(DyeColor.RED, entries[id("cod")])
        assertEquals(DyeColor.RED, entries[id("salmon")])
        ColorOverrides.set(id("cod_bucket"), DyeColor.GREEN, directory.resolve("overrides.toml"))
        assertEquals(DyeColor.RED, entityPropertyEntries()[id("cod")])
        assertEquals(DyeColor.RED, ColorLookup.resolveSource(id("salmon")).color)
    }

    @Test
    fun `entity assignments follow overrides and fall back to the default when removed`() {
        // Given
        val trident = id("trident")
        ColorOverrides.set(trident, DyeColor.YELLOW, directory.resolve("overrides.toml"))
        ColorOverrides.set(id("end_crystal"), DyeColor.PINK, directory.resolve("overrides.toml"))
        // When
        val content = renderEntityPropertiesFile()
        // Then
        assertEquals(DyeColor.YELLOW, dyeOfEntity(content, trident))
        assertEquals(DyeColor.PINK, dyeOfEntity(content, id("end_crystal")))
        assertEquals(DyeColor.PINK, dyeOfEntity(content, EntityColorBindings.END_CRYSTAL_BEAM))
        ColorOverrides.remove(trident, directory.resolve("overrides.toml"))
        assertEquals(DyeColor.CYAN, dyeOfEntity(renderEntityPropertiesFile(), trident))
    }

    @Test
    fun `the leash knot moves with the lead so a changed assignment reloads the leash program`() {
        // Given
        assertEquals(EntityColorBindings.LEASH_ITEM, EntityColorBindings.wholeEntity.getValue(id("leash_knot")))
        val before = renderEntityPropertiesFile()
        // When
        ColorOverrides.set(EntityColorBindings.LEASH_ITEM, DyeColor.LIME, directory.resolve("overrides.toml"))
        val after = renderEntityPropertiesFile()
        // Then
        assertEquals(DyeColor.BROWN, dyeOfEntity(before, id("leash_knot")))
        assertEquals(DyeColor.LIME, dyeOfEntity(after, id("leash_knot")))
        assertNotEquals(before, after)
    }

    @Test
    fun `body only entities and unbound entities stay out of the entity properties`() {
        // When
        val identifiers = entityIdentifiers(renderEntityPropertiesFile())
        // Then
        val excluded = listOf("armor_stand", "item_frame", "glow_item_frame", "painting", "fishing_bobber", "tnt", "arrow")
        for (entity in excluded) assertFalse("minecraft:$entity" in identifiers, "minecraft:$entity is not bound")
        assertTrue(EntityColorBindings.bodyOnly.keys.none { it.toString() in identifiers })
    }

    @Test
    fun `wall heads resolve like their floor head and follow its assignment`() {
        // Given
        for ((wall, floor) in EntityColorBindings.wallHeads) {
            assertEquals(ColorLookup.resolveSource(floor), ColorLookup.resolveSource(wall), "$wall")
        }
        val creeper = id("creeper_head")
        ColorOverrides.set(creeper, DyeColor.CYAN, directory.resolve("overrides.toml"))
        // When
        val entries = blockPropertyEntries()
        // Then
        assertEquals(ColorSource(DyeColor.CYAN, ColorSource.Kind.OVERRIDE), ColorLookup.resolveSource(id("creeper_wall_head")))
        assertEquals(DyeColor.CYAN, entries[creeper])
        assertEquals(DyeColor.CYAN, entries[id("creeper_wall_head")])
    }

    @Test
    fun `all fourteen head blocks are written even when they resolve to the gray default`() {
        // Given
        assertTrue(ColorOverrides.entries().isEmpty())
        assertEquals(14, EntityColorBindings.headBlocks.size)
        // When
        val content = renderBlockPropertiesFile()
        val entries = blockPropertyEntries()
        // Then
        for (head in EntityColorBindings.headBlocks) {
            assertTrue(head in entries, "$head is emitted")
            assertTrue(
                content.lineSequence().any {
                    it.startsWith("block.${colorId(entries.getValue(head))}=") && head.toString() in it.substringAfter('=').split(' ')
                },
                "$head sits on the line of ${entries[head]}",
            )
        }
        for ((wall, floor) in EntityColorBindings.wallHeads) assertEquals(entries[floor], entries[wall], "$wall")
    }

    @Test
    fun `only wall heads are redirected and other blocks keep their own color`() {
        // Given
        val blocks = BuiltInRegistries.BLOCK.keySet().filter { it.namespace == "minecraft" }
        // When
        val redirected = blocks.filter { EntityColorBindings.colorKey(it) != it }
        // Then
        assertEquals(EntityColorBindings.wallHeads.keys, redirected.toSet())
        for (plant in listOf("oak_sapling", "wheat", "short_grass", "poppy", "oak_leaves", "kelp")) {
            val block = id(plant)
            assertSame(block, EntityColorBindings.colorKey(block))
        }
    }

    @Test
    fun `the leash marker is replaced for the leash program only`() {
        // Given
        val fragment = "void main() {}\n${LeashShaderMarker.UNMARKED}\nvoid other() {}\n"
        // When
        val leash = LeashShaderMarker.mark(fragment, colorId(DyeColor.BROWN))
        // Then
        assertTrue("const int COLORPROGRESS_LEASH_COLOR_ID = 20012;" in leash)
        assertFalse(LeashShaderMarker.UNMARKED in leash)
        assertEquals(fragment.replace(LeashShaderMarker.UNMARKED, "const int COLORPROGRESS_LEASH_COLOR_ID = 20012;"), leash)
        for (name in listOf("basic", "lines", "shadow_leash", "leash_knot", "Leash", "")) {
            assertSame(fragment, LeashShaderMarker.mark(name, fragment), "program $name")
        }
        assertSame(null, LeashShaderMarker.mark("leash", null))
        val unrelated = "void main() {}"
        assertSame(unrelated, LeashShaderMarker.mark("leash", unrelated))
    }

    @Test
    fun `the leash marker takes the lead's resolved color`() {
        // Given
        val fragment = "${LeashShaderMarker.UNMARKED}\n"
        ColorOverrides.set(EntityColorBindings.LEASH_ITEM, DyeColor.LIME, directory.resolve("overrides.toml"))
        // When
        val marked = LeashShaderMarker.mark(LeashShaderMarker.LEASH_PROGRAM, fragment)
        // Then
        assertEquals("const int COLORPROGRESS_LEASH_COLOR_ID = ${colorId(DyeColor.LIME)};\n", marked)
    }

    @Test
    fun `the shader pack carries the leash marker exactly once and keeps -1 as the default`() {
        // When
        val basic = Files.readString(Path.of("docs/dev/b1/shaderpack/ColorProgress-B1/shaders/lib/gbuffers_basic.fsh"))
        // Then
        assertEquals(1, Regex(Regex.escape(LeashShaderMarker.UNMARKED)).findAll(basic).count())
        val program = Files.readString(Path.of("docs/dev/b1/shaderpack/ColorProgress-B1/shaders/gbuffers_basic.fsh"))
        assertTrue("/lib/gbuffers_basic.fsh" in program)
    }

    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}
