package net.yukulab.colorprogress

import me.shedaniel.autoconfig.ConfigData
import me.shedaniel.autoconfig.annotation.Config
import me.shedaniel.autoconfig.annotation.ConfigEntry
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger(MOD_ID)

// AutoConfig resolves the name against the config dir, so the slash keeps this
// under config/colorprogress/ alongside color-assignments.toml instead of a
// top-level colorprogress.toml.
@Config(name = "$MOD_ID/general")
class ModConfig : ConfigData {
    var bossForcedPhaseTicks: Int = 24000
    var bossBreathIntervalTicks: Int = 100
    var requiredTypesPerColor: MutableMap<String, Int> =
        DyeColor.entries.associateTo(linkedMapOf()) { color -> color.getName() to 16 }
    var bossColors: MutableList<String> =
        mutableListOf("minecraft:wither=black", "minecraft:ender_dragon=purple")
    var craftingExemptRecipes: MutableList<String> = mutableListOf()

    /**
     * Deploy the bundled B1 prototype shader pack next to Iris on startup and select it
     * when no shader pack has been chosen yet. A different pack the user selected is
     * always left untouched.
     */
    var autoDeployShaderpack: Boolean = true

    fun bossColorEntries(): List<Pair<Identifier, DyeColor>> = bossColors.mapNotNull { entry ->
        val separator = entry.indexOf('=')
        if (separator <= 0 || separator == entry.lastIndex) {
            logger.warn("Ignoring invalid boss color entry: {}", entry)
            return@mapNotNull null
        }

        val idText = entry.substring(0, separator)
        val id = if (idText.contains(':')) {
            runCatching { Identifier.parse(idText) }.getOrNull()
        } else {
            null
        }
        val color = DyeColor.byName(entry.substring(separator + 1), null)
        if (id == null || color == null) {
            logger.warn("Ignoring invalid boss color entry: {}", entry)
            null
        } else {
            id to color
        }
    }

    @ConfigEntry.Gui.CollapsibleObject
    var restrictions: Restrictions = Restrictions()

    class Restrictions {
        var crafting: Boolean = true
        var blockInteraction: Boolean = true
        var tool: Boolean = true
        var attack: Boolean = true
        var consumeUse: Boolean = true
        var equip: Boolean = true
        var fuel: Boolean = true
        var enchant: Boolean = true
        var trade: Boolean = true
        var piglin: Boolean = true
        var bossDamage: Boolean = true
    }
}
