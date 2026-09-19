package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfigClient
import me.shedaniel.clothconfig2.gui.ClothConfigScreen
import me.shedaniel.clothconfig2.gui.entries.IntegerListEntry
import me.shedaniel.clothconfig2.gui.entries.SubCategoryListEntry
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.DyeColor
import org.apache.commons.lang3.function.FailableConsumer
import javax.imageio.ImageIO

class ConfigScreenClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.input.resizeWindow(960, 540)
        lateinit var screen: Screen
        context.runOnClient(
            FailableConsumer { _ ->
                screen = AutoConfigClient.getConfigScreen(ModConfig::class.java, null).get()
            },
        )
        context.setScreen { screen }
        context.waitForScreen(ClothConfigScreen::class.java)
        try {
            context.runOnClient(
                FailableConsumer { _ -> requiredTypesGroups(screen).forEach { it.isExpanded = true } },
            )
            context.input.setCursorPos(0.0, 0.0)
            context.waitTicks(5)
            val screenshotPath = context.takeScreenshot(
                TestScreenshotOptions.of("config-screen-required-types")
                    .withDestinationDir(FabricLoader.getInstance().gameDir.resolve("../../../build").normalize())
                    .disableCounterPrefix(),
            ).toAbsolutePath()
            context.runOnClient(
                FailableConsumer { _ ->
                    // Cloth 26.2.155 exposes SubCategoryListEntry.getValue() and IntegerListEntry publicly.
                    // Count editable integer children of this exact group, not every value equal to 16:
                    // other settings can share that value, and configured color thresholds can differ.
                    // The group's translated Component resolves before/after translations are added.
                    val groups = requiredTypesGroups(screen)
                    val entries = groups.flatMap { it.value }.filterIsInstance<IntegerListEntry>()
                        .filter { it.isEditable && it.isDisplayed }
                    val labels = entries.map { it.fieldName.string }
                    val expected = DyeColor.entries.size
                    println(
                        "ColorProgress config screen evidence: found ${entries.size} of $expected " +
                            "editable integer entries; groups=${groups.size}; labels=${labels.take(5)}; screenshot=$screenshotPath",
                    )
                    val image = ImageIO.read(screenshotPath.toFile())
                    check(image != null && image.width > 0 && image.height > 0) { "Invalid screenshot: $screenshotPath" }
                    check(entries.size == expected) { "requiredTypesPerColor: found ${entries.size} of $expected editable integer entries" }
                    check(groups.size == 1) { "Expected exactly one requiredTypesPerColor collapsible" }
                    check(labels.distinct().size == expected) { "Expected distinct labels for all dye colors: $labels" }
                    check(labels.all { it.isNotBlank() && !it.startsWith("text.autoconfig.colorprogress/") }) {
                        "Untranslated dye-color labels: $labels"
                    }
                },
            )
        } finally {
            context.setScreen { TitleScreen() }
            context.waitForScreen(TitleScreen::class.java)
        }
    }

    private fun requiredTypesGroups(screen: Screen): List<SubCategoryListEntry> {
        val header = Component.translatable("text.autoconfig.colorprogress/general.option.requiredTypesPerColor").string
        // ClothConfigScreen.init() adds its public ListWidget to Screen.children().
        return screen.children().filterIsInstance<ClothConfigScreen.ListWidget<*>>()
            .flatMap { it.children() }
            .filterIsInstance<SubCategoryListEntry>()
            .filter { it.fieldName.string == header }
    }
}
