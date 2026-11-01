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
    override fun validatePostLoad() {
        gontaro.guardianSummonMultiplier = gontaro.effectiveGuardianSummonMultiplier()
    }

    /** ボス「ゴンたろう」関連の設定。汎用ボスの対応色(bossColors)とは別物。 */
    @ConfigEntry.Gui.CollapsibleObject
    var gontaro: GontaroBoss = GontaroBoss()

    @ConfigEntry.Gui.CollapsibleObject
    var requiredTypesPerColor: RequiredTypesPerColor = RequiredTypesPerColor()
    var bossColors: MutableList<String> =
        mutableListOf(
            "minecraft:wither=black",
            "minecraft:ender_dragon=purple",
            "minecraft:evoker=gray",
            "minecraft:piglin_brute=yellow",
            "minecraft:elder_guardian=cyan",
            "minecraft:warden=green",
        )
    var craftingExemptRecipes: MutableList<String> = mutableListOf()

    /**
     * Deploy the bundled B1 prototype shader pack next to Iris on startup and select it
     * when no shader pack has been chosen yet. A different pack the user selected is
     * always left untouched.
     */
    var autoDeployShaderpack: Boolean = true

    fun requiredTypesFor(color: DyeColor): Int = when (color) {
        DyeColor.WHITE -> requiredTypesPerColor.white
        DyeColor.ORANGE -> requiredTypesPerColor.orange
        DyeColor.MAGENTA -> requiredTypesPerColor.magenta
        DyeColor.LIGHT_BLUE -> requiredTypesPerColor.light_blue
        DyeColor.YELLOW -> requiredTypesPerColor.yellow
        DyeColor.LIME -> requiredTypesPerColor.lime
        DyeColor.PINK -> requiredTypesPerColor.pink
        DyeColor.GRAY -> requiredTypesPerColor.gray
        DyeColor.LIGHT_GRAY -> requiredTypesPerColor.light_gray
        DyeColor.CYAN -> requiredTypesPerColor.cyan
        DyeColor.PURPLE -> requiredTypesPerColor.purple
        DyeColor.BLUE -> requiredTypesPerColor.blue
        DyeColor.BROWN -> requiredTypesPerColor.brown
        DyeColor.GREEN -> requiredTypesPerColor.green
        DyeColor.RED -> requiredTypesPerColor.red
        DyeColor.BLACK -> requiredTypesPerColor.black
    }

    data class RequiredTypesPerColor(
        var white: Int = 16,
        var orange: Int = 16,
        var magenta: Int = 16,
        var light_blue: Int = 16,
        var yellow: Int = 16,
        var lime: Int = 16,
        var pink: Int = 16,
        var gray: Int = 16,
        var light_gray: Int = 16,
        var cyan: Int = 16,
        var purple: Int = 16,
        var blue: Int = 16,
        var brown: Int = 16,
        var green: Int = 16,
        var red: Int = 16,
        var black: Int = 16,
    ) {
        fun set(color: DyeColor, value: Int) {
            when (color) {
                DyeColor.WHITE -> white = value
                DyeColor.ORANGE -> orange = value
                DyeColor.MAGENTA -> magenta = value
                DyeColor.LIGHT_BLUE -> light_blue = value
                DyeColor.YELLOW -> yellow = value
                DyeColor.LIME -> lime = value
                DyeColor.PINK -> pink = value
                DyeColor.GRAY -> gray = value
                DyeColor.LIGHT_GRAY -> light_gray = value
                DyeColor.CYAN -> cyan = value
                DyeColor.PURPLE -> purple = value
                DyeColor.BLUE -> blue = value
                DyeColor.BROWN -> brown = value
                DyeColor.GREEN -> green = value
                DyeColor.RED -> red = value
                DyeColor.BLACK -> black = value
            }
        }
    }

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

    class GontaroBoss {
        var forcedPhaseTicks: Int = 24000
        var breathIntervalTicks: Int = 100

        /** ボス戦中に筆（ブレス発射位置）へ矢などの投射物が当たると、その後この時間ブレスの発射を止める。 */
        var breathStopTicks: Int = 200

        /** ブレス停止の終了後、筆への投射物で再び停止できるまでの時間。0で待ち時間なし。 */
        var breathStopCooldownTicks: Int = 200

        /** ボスの最大体力。 */
        var maxHealth: Int = 640

        /** 各種の基本召喚数。小型4種は5倍、飛行2種は3倍、灰色は騎乗組数。固定3ウェーブのTNTには影響しない。 */
        var summonCount: Int = 4

        /** ガーディアンだけに適用する基本召喚数の倍率。0.5〜1.5で調整し、召喚数の端数は切り捨てる。 */
        var guardianSummonMultiplier: Double = 1.0

        fun effectiveGuardianSummonMultiplier(): Double = guardianSummonMultiplier.takeIf { it.isFinite() }?.coerceIn(0.5, 1.5) ?: 1.0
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

        /** 黄緑が未解放の間は、エンドポータルフレームにエンダーアイをはめられなくする。 */
        var endPortal: Boolean = true

        /** 黒が未解放の間は、ネザーポータルを開通できなくする。 */
        var netherPortal: Boolean = true
    }
}
