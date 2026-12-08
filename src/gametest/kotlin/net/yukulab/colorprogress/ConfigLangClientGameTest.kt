package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.language.I18n
import org.apache.commons.lang3.function.FailableConsumer

class ConfigLangClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.runOnClient(
            FailableConsumer { client ->
                val originalLanguage = client.languageManager.selected
                val originalOption = client.options.languageCode
                try {
                    for (language in listOf("ja_jp", "en_us")) {
                        selectLanguage(client, language)
                        for (translation in translations) {
                            val key = "text.autoconfig.colorprogress/general.${translation.suffix}"
                            val expected = if (language == "ja_jp") translation.japanese else translation.english
                            val resolved = I18n.get(key)
                            check(resolved != key && resolved.contains(expected)) {
                                "$language: $key resolved to '$resolved', expected '$expected'"
                            }
                            println("ColorProgress config language evidence: $language $key = $resolved")
                        }
                    }
                } finally {
                    selectLanguage(client, originalLanguage)
                    client.options.languageCode = originalOption
                }
                check(client.languageManager.selected == originalLanguage)
                check(client.options.languageCode == originalOption)
            },
        )
    }

    private fun selectLanguage(client: Minecraft, language: String) {
        client.languageManager.selected = language
        client.options.languageCode = language
        // This synchronous reload injects the real client Language before I18n assertions.
        client.languageManager.onResourceManagerReload(client.resourceManager)
    }

    private data class Translation(val suffix: String, val english: String, val japanese: String)

    companion object {
        private val translations = listOf(
            Translation("title", "ColorProgress", "ColorProgress 設定"),
            Translation("option.requiredTypesPerColor", "Offering types required per color", "色ごとの解放に必要な種類数"),
            Translation("option.bossColors", "Boss color requirements", "ボスの対応色"),
            Translation("option.restrictions.trade", "Restrict trading", "取引を制限"),
            Translation("option.restrictions.endPortal", "Restrict end portal activation", "エンドポータルの開通を制限"),
            Translation("option.restrictions.netherPortal", "Restrict nether portal activation", "ネザーポータルの開通を制限"),
            Translation("option.gontaro", "Gontaro boss", "ボス「ゴンたろう」"),
            Translation("option.gontaro.forcedPhaseTicks", "Summon timeout per boss phase (ticks)", "ボス各フェーズの召喚体クリアまでの時間"),
            Translation("option.gontaro.breathIntervalTicks", "Boss breath interval (ticks)", "ボスのブレス間隔(tick)"),
            Translation("option.gontaro.breathStopTicks", "Breath stop after brush hit (ticks)", "筆に矢を当てた後のブレス停止時間"),
            Translation("option.gontaro.breathStopCooldownTicks", "Brush interruption cooldown (ticks)", "筆の再中断クールタイム(tick)"),
            Translation("option.gontaro.maxHealth", "Boss max health", "ボスの最大体力"),
            Translation("option.gontaro.summonCount", "Summoned mobs per species", "フェーズごとの各種召喚モブ数"),
            Translation("option.gontaro.guardianSummonMultiplier", "Guardian summon multiplier", "ガーディアン召喚数の倍率"),
            Translation("option.gontaro.phaseSummonMultipliers", "Summon multiplier per phase", "フェーズ別の召喚数倍率"),
            Translation("option.gontaro.phaseSummonMultipliers.white", "White phase", "白色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.orange", "Orange phase", "橙色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.magenta", "Magenta phase", "赤紫色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.light_blue", "Light Blue phase", "空色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.yellow", "Yellow phase", "黄色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.lime", "Lime phase", "黄緑色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.pink", "Pink phase", "桃色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.gray", "Gray phase", "灰色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.light_gray", "Light Gray phase", "薄灰色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.cyan", "Cyan phase", "青緑色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.purple", "Purple phase", "紫色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.blue", "Blue phase", "青色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.brown", "Brown phase", "茶色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.green", "Green phase", "緑色フェーズ"),
            Translation("option.gontaro.phaseSummonMultipliers.black", "Black phase", "黒色フェーズ"),
            Translation("option.requiredTypesPerColor.white", "White", "白色"),
            Translation("option.requiredTypesPerColor.orange", "Orange", "橙色"),
            Translation("option.requiredTypesPerColor.magenta", "Magenta", "赤紫色"),
            Translation("option.requiredTypesPerColor.light_blue", "Light Blue", "空色"),
            Translation("option.requiredTypesPerColor.yellow", "Yellow", "黄色"),
            Translation("option.requiredTypesPerColor.lime", "Lime", "黄緑色"),
            Translation("option.requiredTypesPerColor.pink", "Pink", "桃色"),
            Translation("option.requiredTypesPerColor.gray", "Gray", "灰色"),
            Translation("option.requiredTypesPerColor.light_gray", "Light Gray", "薄灰色"),
            Translation("option.requiredTypesPerColor.cyan", "Cyan", "青緑色"),
            Translation("option.requiredTypesPerColor.purple", "Purple", "紫色"),
            Translation("option.requiredTypesPerColor.blue", "Blue", "青色"),
            Translation("option.requiredTypesPerColor.brown", "Brown", "茶色"),
            Translation("option.requiredTypesPerColor.green", "Green", "緑色"),
            Translation("option.requiredTypesPerColor.red", "Red", "赤色"),
            Translation("option.requiredTypesPerColor.black", "Black", "黒色"),
        )
    }
}
