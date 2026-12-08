package net.yukulab.colorprogress.datagen

import com.google.gson.JsonParser
import me.shedaniel.autoconfig.annotation.ConfigEntry
import net.yukulab.colorprogress.ModConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.reflect.Field
import java.nio.file.Files
import java.nio.file.Path

/**
 * AutoConfig shows an `<option>.@Tooltip` translation only for a field annotated with [ConfigEntry.Gui.Tooltip].
 * Without the annotation the text never reaches the config screen and silently goes stale (such tooltips kept
 * advertising the summon multiplier default 1.0 after it became 4.0). Tooltip keys in [langEntries] and in the
 * committed generated lang files must therefore belong to an annotated field.
 */
class ConfigTooltipKeysTest {
    @Test
    fun `config tooltip translations exist only for fields that show a tooltip`() {
        val sources = mapOf(
            "LangEntries" to langEntries.map { it.key },
            "en_us.json" to generatedLangKeys("en_us"),
            "ja_jp.json" to generatedLangKeys("ja_jp"),
        )
        for ((source, keys) in sources) {
            val optionKeys = keys.filter { it.startsWith(OPTION_PREFIX) }
            assertTrue(optionKeys.isNotEmpty(), "$source: no config option keys found")
            val unused = optionKeys.filter { TOOLTIP_MARKER in it }.filterNot { key ->
                val path = key.removePrefix(OPTION_PREFIX).substringBefore(TOOLTIP_MARKER)
                field(path)?.isAnnotationPresent(ConfigEntry.Gui.Tooltip::class.java) == true
            }
            assertEquals(emptyList<String>(), unused, "$source: tooltip keys that the config screen never shows")
        }
    }

    private fun field(path: String): Field? {
        var type: Class<*> = ModConfig::class.java
        var field: Field? = null
        for (name in path.split('.')) {
            field = runCatching { type.getDeclaredField(name) }.getOrNull() ?: return null
            type = field.type
        }
        return field
    }

    private fun generatedLangKeys(locale: String): Set<String> =
        JsonParser.parseString(Files.readString(Path.of("src/main/generated/assets/colorprogress/lang/$locale.json")))
            .asJsonObject.keySet()

    private companion object {
        const val OPTION_PREFIX = "text.autoconfig.colorprogress/general.option."
        const val TOOLTIP_MARKER = ".@Tooltip"
    }
}
