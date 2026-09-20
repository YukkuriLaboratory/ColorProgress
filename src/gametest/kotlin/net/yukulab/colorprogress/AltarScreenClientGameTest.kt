package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.client.screen.AltarScreen
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

class AltarScreenClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.input.resizeWindow(960, 540)
        context.worldBuilder().create().use { singleplayer ->
            context.waitTicks(5)

            context.setScreen {
                val client = Minecraft.getInstance()
                client.options.guiScale().set(1)
                client.resizeGui()

                val player = client.player ?: throw AssertionError("Player is null")
                val inventory = player.inventory

                val mask = 1 shl DyeColor.BROWN.ordinal
                val counts = IntArray(16) { if (it == DyeColor.GRAY.ordinal) 15 else 0 }
                val required = IntArray(16) { 16 }
                val offered = List(16) { index ->
                    if (index == 0) {
                        listOf(
                            Identifier.parse("minecraft:snow_block"),
                            Identifier.parse("minecraft:white_wool"),
                            Identifier.parse("minecraft:quartz_block"),
                        )
                    } else {
                        emptyList()
                    }
                }
                ClientUnlockState.update(mask, counts.toList(), required.toList(), offered)

                val menu = AltarMenu(1, inventory)
                menu.getSlot(0).set(ItemStack(Items.SNOW_BLOCK))

                AltarScreen(menu, inventory, Component.literal("Altar"))
            }

            context.waitForScreen(AltarScreen::class.java)
            context.input.setCursorPos(0.0, 0.0)
            context.waitTicks(5)

            val screenshotPath = context.takeScreenshot(
                TestScreenshotOptions.of("altar-screen-test")
                    .withDestinationDir(FabricLoader.getInstance().gameDir.resolve("../../../build").normalize())
                    .disableCounterPrefix(),
            )

            val file = screenshotPath.toFile()
            check(file.exists()) { "Screenshot file does not exist: $screenshotPath" }
            check(file.length() > 10_000) { "Screenshot is too small (${file.length()} bytes), likely blank" }

            val before = ImageIO.read(file)
            // Panel origin is (320, 143); hover the first color cell, away from inventory slots.
            context.input.setCursorPos(336.0, 169.0)
            context.waitTicks(3)
            val hovered = screenshot(context, "altar-offered-tooltip")
            var changed = 0
            var textPixels = 0
            for (y in 157 until 179) {
                for (x in 348 until 405) {
                    val rgb = hovered.getRGB(x, y) and 0xFFFFFF
                    if (rgb != (before.getRGB(x, y) and 0xFFFFFF)) changed++
                    if (rgb == 0xFFFFFF) textPixels++
                }
            }
            val sample = hovered.getRGB(348, 157).toUInt().toString(16)
            println("Altar tooltip evidence: changed=$changed textPixels=$textPixels sample=$sample")
            check(changed > 700) { "Offered tooltip background did not render: $changed pixels changed" }
            check(textPixels > 30) { "Offered tooltip text did not render: $textPixels white pixels" }

            context.input.setCursorPos(0.0, 0.0)
            context.waitTicks(3)
            val exited = screenshot(context, "altar-offered-tooltip-exited")
            for (y in 157 until 179) {
                for (x in 348 until 405) {
                    check(before.getRGB(x, y) == exited.getRGB(x, y)) { "Tooltip persisted after leaving cell at $x,$y" }
                }
            }

            context.setScreen { null }
            context.waitForScreen(null)
        }

        context.waitForScreen(TitleScreen::class.java)
    }

    private fun screenshot(context: ClientGameTestContext, name: String): BufferedImage = ImageIO.read(
        context.takeScreenshot(
            TestScreenshotOptions.of(name)
                .withDestinationDir(FabricLoader.getInstance().gameDir.resolve("../../../build").normalize())
                .disableCounterPrefix(),
        ).toFile(),
    )
}
