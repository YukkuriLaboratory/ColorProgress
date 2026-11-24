package net.yukulab.colorprogress.color

import me.shedaniel.cloth.clothconfig.shadowed.com.moandjiezana.toml.Toml
import me.shedaniel.cloth.clothconfig.shadowed.com.moandjiezana.toml.TomlWriter
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

object ColorOverrides {
    private val logger = LoggerFactory.getLogger(ColorOverrides::class.java)
    private val colors = DyeColor.VALUES.associateBy(DyeColor::getName)
    private val defaultPath: Path
        get() = FabricLoader.getInstance().configDir.resolve("colorprogress/color-assignments.toml")

    @Volatile
    private var overrides: Map<Identifier, DyeColor> = emptyMap()
    private var localOverrides: Map<Identifier, DyeColor> = emptyMap()

    fun load() = load(defaultPath, ::isKnown)

    /**
     * Blocks without an item of their own (tall seagrass, dripleaf stems, cave vines) are only reachable by their
     * block identifier, so an assignment may name either registry.
     */
    internal fun isKnown(id: Identifier): Boolean = BuiltInRegistries.ITEM.containsKey(id) || BuiltInRegistries.BLOCK.containsKey(id)

    @Synchronized
    internal fun load(path: Path, isKnown: (Identifier) -> Boolean) {
        overrides = try {
            if (Files.notExists(path)) {
                persist(path, emptyMap())
                emptyMap()
            } else {
                parse(Files.readString(path), isKnown)
            }
        } catch (exception: IOException) {
            logger.warn("Unable to load ColorProgress color assignments", exception)
            emptyMap()
        }
        localOverrides = overrides
        ColorLookup.invalidateCache()
    }

    @Synchronized
    fun applySynced(assignments: Map<Identifier, DyeColor>) {
        overrides = assignments.toMap()
        ColorLookup.invalidateCache()
    }

    fun colorFor(id: Identifier): DyeColor? = overrides[id]

    fun set(id: Identifier, color: DyeColor) = set(id, color, defaultPath)

    @Synchronized
    internal fun set(id: Identifier, color: DyeColor, path: Path) {
        val updated = localOverrides + (id to color)
        persist(path, updated)
        localOverrides = updated
        overrides = updated
    }

    fun remove(id: Identifier): Boolean = remove(id, defaultPath)

    @Synchronized
    internal fun remove(id: Identifier, path: Path): Boolean {
        if (id !in localOverrides) return false
        val updated = localOverrides - id
        persist(path, updated)
        localOverrides = updated
        overrides = updated
        return true
    }

    fun entries(): Map<Identifier, DyeColor> = overrides.toMap()

    internal fun parse(
        content: String,
        isKnown: (Identifier) -> Boolean = { true },
        warn: (String) -> Unit = { logger.warn(it) },
    ): Map<Identifier, DyeColor> {
        if (content.lineSequence().any { it.matches(Regex("\\s*[^#=]+?=\\s*(#.*)?")) }) {
            warn("Malformed ColorProgress color assignments: assignment without a value")
            return emptyMap()
        }
        val table = try {
            val value = Toml().read("$content\n").toMap()["overrides"] ?: return emptyMap()
            value as? Map<*, *> ?: run {
                warn("ColorProgress overrides must be a TOML table")
                return emptyMap()
            }
        } catch (exception: IllegalStateException) {
            warn("Malformed ColorProgress color assignments: ${exception.message}")
            return emptyMap()
        }
        return buildMap {
            table.forEach { (key, value) ->
                // toml4j retains the delimiters of quoted keys in toMap().
                val id = (key as? String)?.removeSurrounding("\"")?.removeSurrounding("'")?.let(Identifier::tryParse)
                val color = colors[value]
                if (id == null || !isKnown(id) || color == null) {
                    warn("Skipping invalid ColorProgress color assignment: $key = $value")
                } else {
                    put(id, color)
                }
            }
        }
    }

    internal fun render(entries: Map<Identifier, DyeColor>): String {
        val header = """
            # ColorProgress color assignments (overrides).
            # Entries override curated colors and automatic color classification.
            # Use quoted item or block identifiers and one of the 16 lowercase dye color names.
            # Blocks without an item (e.g. "minecraft:tall_seagrass") are assigned by their block identifier.
            # Edit while the game is stopped; commands persist changes immediately.
            # Example entry inside [overrides]:
            # "minecraft:diamond_sword" = "blue"

        """.trimIndent()
        val values = entries.entries.sortedBy { it.key.toString() }.associate { it.key.toString() to it.value.getName() }
        return header + if (values.isEmpty()) "[overrides]\n" else TomlWriter().write(mapOf("overrides" to values))
    }

    internal fun persist(path: Path, entries: Map<Identifier, DyeColor>) {
        Files.createDirectories(path.toAbsolutePath().parent)
        val temporary = path.resolveSibling("${path.fileName}.tmp")
        Files.writeString(temporary, render(entries))
        try {
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
