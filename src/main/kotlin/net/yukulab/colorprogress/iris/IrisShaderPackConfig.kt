package net.yukulab.colorprogress.iris

/**
 * Pure helpers for selecting the bundled shader pack inside Iris's `iris.properties`
 * without clobbering keys Iris or the user already wrote there.
 *
 * Kept free of Minecraft/Fabric types so the merge behavior is unit-testable.
 */
object IrisShaderPackConfig {
    const val PACK_NAME = "ColorProgress-B1"

    private const val SHADER_PACK_KEY = "shaderPack"
    private const val ENABLE_SHADERS_KEY = "enableShaders"

    /**
     * Outcome of merging our pack selection into existing `iris.properties` content.
     *
     * @property content new file content to write, or null when the existing file must be
     * left untouched (a different shader pack was selected, or the bundled pack is already
     * selected and the user's shader on/off choice stands)
     * @property packSelected whether the resulting configuration selects [PACK_NAME]
     */
    data class MergeResult(val content: String?, val packSelected: Boolean)

    /** Returns the currently selected shader pack, or null when none is selected. */
    fun currentPack(existingContent: String?): String? = existingContent
        ?.lines()
        ?.firstOrNull { it.startsWith("$SHADER_PACK_KEY=") }
        ?.substringAfter('=')
        ?.trim()
        // Older Iris versions wrote the literal "null" when no pack was selected.
        ?.takeIf { it.isNotEmpty() && it != "null" }

    /**
     * Merges the selection of [packName] into [existingContent].
     *
     * `iris.properties` is plain `key=value` lines; comments and unrelated keys pass
     * through untouched, and only `shaderPack`/`enableShaders` lines are added or
     * replaced. If the user already selected a different pack, the file is respected
     * and left untouched ([MergeResult.content] is null); the same applies when the
     * bundled pack is already selected, so a shader pack the user disabled is never
     * silently re-enabled on the next launch.
     */
    fun merge(existingContent: String?, packName: String = PACK_NAME): MergeResult {
        val current = currentPack(existingContent)
        if (current != null && current != packName) {
            return MergeResult(content = null, packSelected = false)
        }
        if (current == packName) {
            return MergeResult(content = null, packSelected = true)
        }

        val lines = existingContent
            ?.takeIf { it.isNotBlank() }
            ?.lines()
            ?.dropLastWhile { it.isBlank() }
            ?.toMutableList()
            ?: mutableListOf()
        setKey(lines, SHADER_PACK_KEY, packName)
        setKey(lines, ENABLE_SHADERS_KEY, "true")
        return MergeResult(content = lines.joinToString("\n").trimEnd() + "\n", packSelected = true)
    }

    private fun setKey(lines: MutableList<String>, key: String, value: String) {
        val entry = "$key=$value"
        val index = lines.indexOfFirst { it.startsWith("$key=") }
        if (index >= 0) {
            lines[index] = entry
        } else {
            lines.add(entry)
        }
    }
}
