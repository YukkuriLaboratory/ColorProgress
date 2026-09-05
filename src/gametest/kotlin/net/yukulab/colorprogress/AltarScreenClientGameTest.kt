package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.client.screen.AltarScreen

class AltarScreenClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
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
                ClientUnlockState.update(mask, counts.toList(), required.toList())

                val menu = AltarMenu(1, inventory)
                menu.getSlot(0).set(ItemStack(Items.SNOW_BLOCK))

                AltarScreen(menu, inventory, Component.literal("Altar"))
            }

            context.waitForScreen(AltarScreen::class.java)
            context.waitTicks(5)

            val screenshotPath = context.takeScreenshot(
                TestScreenshotOptions.of("altar-screen-test")
                    .withDestinationDir(FabricLoader.getInstance().gameDir.resolve("../../../build").normalize())
                    .disableCounterPrefix(),
            )

            val file = screenshotPath.toFile()
            check(file.exists()) { "Screenshot file does not exist: $screenshotPath" }
            check(file.length() > 10_000) { "Screenshot is too small (${file.length()} bytes), likely blank" }

            context.setScreen { null }
            context.waitForScreen(null)
        }

        context.waitForScreen(TitleScreen::class.java)
    }
}
