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
            Translation("option.requiredTypesPerColor.@Tooltip", "Map each dye color name", "染料の色名ごとに"),
            Translation("option.bossColors", "Boss color requirements", "ボスの対応色"),
            Translation("option.restrictions.trade", "Restrict trading", "取引を制限"),
            Translation("option.restrictions.trade.@Tooltip", "Prevent trades with villagers", "村人や行商人との取引"),
        )
    }
}
