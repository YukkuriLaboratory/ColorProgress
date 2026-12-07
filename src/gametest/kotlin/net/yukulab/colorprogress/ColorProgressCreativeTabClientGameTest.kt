package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.resources.language.I18n
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.item.CreativeModeTabs
import net.minecraft.world.item.ItemStack
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.registry.ModCreativeTabs
import net.yukulab.colorprogress.registry.ModItems
import org.apache.commons.lang3.function.FailableConsumer

/**
 * The ColorProgress creative tab on a real client: icon, exactly the shrine and the brush, the title in both languages,
 * and the torii portal item registered but listed in no tab (searching included), with operator tabs shown.
 */
class ColorProgressCreativeTabClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use {
            context.runOnClient(
                FailableConsumer { client ->
                    val level = checkNotNull(client.level)
                    CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), true, level.registryAccess())
                    val tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(ModCreativeTabs.MAIN_KEY)
                    val contents = tab.displayItems.map { BuiltInRegistries.ITEM.getKey(it.item).toString() }
                    println(
                        "ColorProgress creative tab evidence: contents=$contents icon=${BuiltInRegistries.ITEM.getKey(tab.iconItem.item)}",
                    )
                    if (!tab.iconItem.`is`(ModItems.COLOR_BRUSH)) failures += "icon is ${tab.iconItem}"
                    if (contents != listOf("colorprogress:altar", "colorprogress:color_brush")) failures += "tab contents: $contents"
                    if (!tab.shouldDisplay()) failures += "the tab is not displayed"

                    val torii = ModBlocks.TORII_PORTAL_ITEM
                    if (BuiltInRegistries.ITEM.getKey(torii).toString() !=
                        "colorprogress:torii_portal"
                    ) {
                        failures += "torii_portal item is not registered"
                    }
                    val listings = CreativeModeTabs.allTabs().flatMap { listed ->
                        val stacks: Collection<ItemStack> = listed.displayItems + listed.searchTabDisplayItems
                        stacks.filter { it.`is`(torii) }.map { BuiltInRegistries.CREATIVE_MODE_TAB.getKey(listed).toString() }
                    }
                    println(
                        "ColorProgress creative tab evidence: tabs listing torii_portal=$listings (of ${CreativeModeTabs.allTabs().size} tabs)",
                    )
                    if (listings.isNotEmpty()) failures += "torii_portal is listed in $listings"

                    val original = client.languageManager.selected
                    val originalOption = client.options.languageCode
                    try {
                        for (language in listOf("ja_jp", "en_us")) {
                            select(client, language, language)
                            val title = tab.displayName.string
                            println("ColorProgress creative tab evidence: $language title=$title")
                            if (title != "ColorProgress" || I18n.get("itemGroup.colorprogress.main") != "ColorProgress") {
                                failures += "$language title resolved to '$title'"
                            }
                        }
                    } finally {
                        select(client, original, originalOption)
                    }
                },
            )
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { "Creative tab failures:\n${failures.joinToString("\n")}" }
    }

    private fun select(client: Minecraft, language: String, option: String) {
        client.languageManager.selected = language
        client.options.languageCode = option
        client.languageManager.onResourceManagerReload(client.resourceManager)
    }
}
