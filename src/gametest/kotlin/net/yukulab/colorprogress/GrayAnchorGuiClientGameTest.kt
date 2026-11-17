package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.world.item.DyeColor
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer

class GrayAnchorGuiClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use {
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.guiScale().set(1)
                    client.resizeGui()
                },
            )
            context.setScreen { GrayAnchorEffectProbeScreen() }
            context.waitForScreen(GrayAnchorEffectProbeScreen::class.java)
            applyMask(context, 65535)
            val original = readScreenshot(takeScreenshot(context, "gray-anchor-gui-all"))
            val samples = buildList {
                for (y in original.height / 2 - 36 until original.height / 2 + 36) {
                    for (x in original.width / 2 - 36 until original.width / 2 + 36) {
                        val rgb = Rgb.fromArgb(original.getRGB(x, y))
                        if (rgb.blue - rgb.red >= 12 && rgb.blue >= rgb.green) add(x to y)
                    }
                }
            }
            check(samples.size >= 100) { "Missing invisibility sprite: ${samples.size}" }
            val failures = mutableListOf<String>()
            for ((name, mask) in listOf(
                "locked" to 0,
                "report" to REPORT,
                "report-owner" to (REPORT or (1 shl DyeColor.LIGHT_BLUE.ordinal)),
            )) {
                applyMask(context, mask)
                val frame = readScreenshot(takeScreenshot(context, "gray-anchor-gui-$name"))
                val restored = samples.count { (x, y) ->
                    val before = Rgb.fromArgb(original.getRGB(x, y))
                    val after = Rgb.fromArgb(frame.getRGB(x, y))
                    after.blue - after.red >= (before.blue - before.red) * 0.5
                }
                val leaks = samples.count { (x, y) -> Rgb.fromArgb(frame.getRGB(x, y)).channelSpread > 2 }
                val examples = samples.filterIndexed { i, _ -> i % maxOf(1, samples.size / 4) == 0 }.take(4).map { (x, y) ->
                    "($x,$y):${Rgb.fromArgb(original.getRGB(x, y))}->${Rgb.fromArgb(frame.getRGB(x, y))}"
                }
                val neutral = Rgb.fromArgb(frame.getRGB(original.width / 2 + 60, original.height / 2))
                val evidence = "GUI invisibility mask=$name restored=$restored/${samples.size} leaks=$leaks neutral=$neutral RGB=$examples"
                println("ColorProgress gray anchor evidence: $evidence")
                if (name == "report-owner") {
                    if (restored < samples.size * 0.95) failures += evidence
                } else if (leaks != 0) {
                    failures += evidence
                }
                if (name != "locked" && neutral.channelSpread < 5) failures += "Near-neutral gray lost: $evidence"
            }
            applyMask(context, 0)
            context.setScreen { null }
            context.waitForScreen(null)
            check(failures.isEmpty()) { failures.joinToString("\n") }
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    private companion object {
        val REPORT = listOf(DyeColor.BROWN, DyeColor.GRAY, DyeColor.LIGHT_GRAY, DyeColor.YELLOW, DyeColor.WHITE)
            .fold(0) { mask, dye -> mask or (1 shl dye.ordinal) }
    }
}
