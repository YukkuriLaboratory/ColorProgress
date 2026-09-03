package net.yukulab.colorprogress

import me.shedaniel.autoconfig.ConfigData
import me.shedaniel.autoconfig.annotation.Config
import me.shedaniel.autoconfig.annotation.ConfigEntry
import net.minecraft.world.item.DyeColor

@Config(name = MOD_ID)
class ModConfig : ConfigData {
    var example: String = "example"
    var requiredTypesPerColor: MutableMap<String, Int> =
        DyeColor.entries.associateTo(linkedMapOf()) { color -> color.getName() to 16 }
    var bossColors: MutableMap<String, String> =
        linkedMapOf(
            "minecraft:wither" to "black",
            "minecraft:ender_dragon" to "purple",
        )
    var craftingExemptRecipes: MutableList<String> = mutableListOf("colorprogress:altar")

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
