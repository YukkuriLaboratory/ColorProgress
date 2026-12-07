package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.client.screen.AltarLayout
import net.yukulab.colorprogress.client.screen.AltarScreen
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs

class GrayscaleGuiClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use {
            configureGui(context)
            verifyInventoryDesaturation(context)
            verifyGreenItems(context)
            verifyAltarExemption(context)
            verifyColorIsolation(context)
            context.setScreen { null }
            context.waitForScreen(null)
        }

        context.waitForScreen(TitleScreen::class.java)
    }

    private fun configureGui(context: ClientGameTestContext) {
        context.runOnClient(
            FailableConsumer { client ->
                client.options.guiScale().set(1)
                client.resizeGui()
            },
        )
        context.waitTicks(RENDER_TICKS)
    }

    private fun verifyInventoryDesaturation(context: ClientGameTestContext) {
        context.setScreen {
            val client = Minecraft.getInstance()
            val player = checkNotNull(client.player) { "Player is null" }
            player.inventoryMenu.getSlot(INVENTORY_MENU_SLOT).set(ItemStack(Items.WOOL.pick(DyeColor.RED)))
            InventoryScreen(player)
        }
        context.waitForScreen(InventoryScreen::class.java)

        applyMask(context, 0)
        val locked = readScreenshot(takeScreenshot(context, "gui-inventory-red-locked"))
        applyMask(context, RED_MASK)
        val unlocked = readScreenshot(takeScreenshot(context, "gui-inventory-red-unlocked"))

        val iconRegion = inventoryIconRegion(unlocked)
        val evidence = grayscaleToRedEvidence(locked, unlocked, iconRegion)
        check(evidence.size >= REQUIRED_ICON_PIXELS) {
            "Inventory red wool did not transition from grayscale to red: count=${evidence.size}, examples=${evidence.take(12)}"
        }
        println("ColorProgress inventory GUI evidence: count=${evidence.size}, examples=${evidence.take(12)}")
    }

    private fun verifyColorIsolation(context: ClientGameTestContext) {
        val cases = listOf(
            Triple("lime", Items.WOOL.pick(DyeColor.LIME), DyeColor.LIME to DyeColor.GREEN),
            Triple("red", Items.WOOL.pick(DyeColor.RED), DyeColor.RED to DyeColor.PINK),
            Triple("pink", Items.WOOL.pick(DyeColor.PINK), DyeColor.PINK to DyeColor.RED),
            Triple("blue", Items.WOOL.pick(DyeColor.BLUE), DyeColor.BLUE to DyeColor.LIGHT_BLUE),
            Triple("light-blue", Items.WOOL.pick(DyeColor.LIGHT_BLUE), DyeColor.LIGHT_BLUE to DyeColor.BLUE),
            Triple("pale-oak", Items.PALE_OAK_LEAVES, DyeColor.LIGHT_GRAY to DyeColor.GREEN),
        )
        val failures = mutableListOf<String>()
        for ((name, item, colors) in cases) {
            context.setScreen {
                val player = checkNotNull(Minecraft.getInstance().player)
                player.inventoryMenu.getSlot(INVENTORY_MENU_SLOT).set(ItemStack(item))
                InventoryScreen(player)
            }
            context.waitForScreen(InventoryScreen::class.java)
            applyMask(context, 65535)
            val original = readScreenshot(takeScreenshot(context, "gui-isolation-$name-original"))
            applyMask(context, 0)
            val locked = readScreenshot(takeScreenshot(context, "gui-isolation-$name-locked"))
            applyMask(context, 1 shl colors.first.ordinal)
            val own = readScreenshot(takeScreenshot(context, "gui-isolation-$name-own"))
            applyMask(context, 1 shl colors.second.ordinal)
            val other = readScreenshot(takeScreenshot(context, "gui-isolation-$name-other"))
            val samples = pixelEvidence(original, locked, inventoryIconRegion(original)) { rgb, _ ->
                if (name == "pale-oak") rgb.channelSpread in 1..12 && rgb.red in 40..160 else rgb.channelSpread >= 30
            }
            val gray = samples.count { it.after.channelSpread <= 2 }
            val restored = samples.count {
                val after = Rgb.fromArgb(own.getRGB(it.x, it.y))
                if (name == "pale-oak") {
                    // Item pixels are decided by item category (LIGHT_GRAY unlocked -> passthrough).
                    maxOf(abs(after.red - it.before.red), abs(after.green - it.before.green), abs(after.blue - it.before.blue)) <= 2
                } else {
                    after.channelSpread >= it.before.channelSpread * 0.8
                }
            }
            val leaks = samples.count { Rgb.fromArgb(other.getRGB(it.x, it.y)).channelSpread > 2 }
            val evidence = "$name GUI isolation: samples=${samples.size}, gray=$gray, restored=$restored, leaks=$leaks, RGB=${samples.take(
                8,
            )}"
            println("ColorProgress $evidence")
            if (samples.size < 8 || gray != samples.size || restored < samples.size * 0.95 || leaks != 0) failures += evidence
        }
        check(failures.isEmpty()) { failures.joinToString("; ") }
    }

    private fun verifyGreenItems(context: ClientGameTestContext) {
        for ((name, item) in listOf("lily-pad" to Items.LILY_PAD, "oak" to Items.OAK_LEAVES, "grass" to Items.GRASS_BLOCK)) {
            context.setScreen {
                val player = checkNotNull(Minecraft.getInstance().player)
                player.inventoryMenu.getSlot(INVENTORY_MENU_SLOT).set(ItemStack(item))
                InventoryScreen(player)
            }
            context.waitForScreen(InventoryScreen::class.java)
            applyMask(context, 65535)
            val original = readScreenshot(takeScreenshot(context, "gui-$name-original"))
            applyMask(context, 0)
            val locked = readScreenshot(takeScreenshot(context, "gui-$name-locked"))
            applyMask(context, 1 shl DyeColor.GREEN.ordinal)
            val green = readScreenshot(takeScreenshot(context, "gui-$name-green"))
            val region = inventoryIconRegion(original)
            val samples = pixelEvidence(original, locked, region) { color, gray ->
                color.green - maxOf(color.red, color.blue) >= 10 && color.green >= 41 &&
                    gray.channelSpread <= GRAYSCALE_TOLERANCE
            }
            val restored = samples.count {
                val after = Rgb.fromArgb(green.getRGB(it.x, it.y))
                maxOf(abs(it.before.red - after.red), abs(it.before.green - after.green), abs(it.before.blue - after.blue)) <= 8
            }
            println("ColorProgress $name GUI evidence: samples=${samples.size}, restored=$restored, RGB=${samples.take(8)}")
            check(samples.size >= REQUIRED_ICON_PIXELS && restored >= samples.size * 0.95) {
                "$name icon did not fully restore: samples=${samples.size}, restored=$restored"
            }
        }
    }

    private fun verifyAltarExemption(context: ClientGameTestContext) {
        context.setScreen {
            val client = Minecraft.getInstance()
            val player = checkNotNull(client.player) { "Player is null" }
            val menu = AltarMenu(2, player.inventory)
            menu.getSlot(ALTAR_INPUT_SLOT).set(ItemStack(Items.WOOL.pick(DyeColor.RED)))
            AltarScreen(menu, player.inventory, Component.literal("Altar"))
        }
        context.waitForScreen(AltarScreen::class.java)

        applyMask(context, RED_MASK)
        val unlocked = readScreenshot(takeScreenshot(context, "gui-altar-red-unlocked"))
        applyMask(context, 0)
        val locked = readScreenshot(takeScreenshot(context, "gui-altar-red-locked"))

        val iconEvidence = redPixels(locked, altarIconRegion(locked))
        check(iconEvidence.size >= REQUIRED_ICON_PIXELS) {
            "Altar input red wool was desaturated: count=${iconEvidence.size}, examples=${iconEvidence.take(12)}"
        }

        val hudEvidence = redToGrayscaleEvidence(unlocked, locked, hudHeartRegion(locked))
        check(hudEvidence.size >= REQUIRED_HUD_PIXELS) {
            "HUD hearts behind AltarScreen did not desaturate: count=${hudEvidence.size}, examples=${hudEvidence.take(12)}"
        }
        println("ColorProgress altar icon evidence: count=${iconEvidence.size}, examples=${iconEvidence.take(12)}")
        println("ColorProgress altar HUD evidence: count=${hudEvidence.size}, examples=${hudEvidence.take(12)}")
    }

    private fun applyMask(context: ClientGameTestContext, mask: Int) {
        context.runOnClient(
            FailableConsumer {
                ClientUnlockState.update(mask, List(DYE_COLOR_COUNT) { 0 }, List(DYE_COLOR_COUNT) { DYE_COLOR_COUNT })
            },
        )
        context.waitTicks(RENDER_TICKS)
    }

    private fun takeScreenshot(context: ClientGameTestContext, name: String): Path {
        val screenshot = context.takeScreenshot(
            TestScreenshotOptions.of(name)
                .withDestinationDir(FabricLoader.getInstance().gameDir.resolve("../../../build").normalize())
                .disableCounterPrefix(),
        )
        val file = screenshot.toFile()
        check(file.isFile) { "Screenshot file does not exist: $screenshot" }
        check(file.length() > MIN_SCREENSHOT_BYTES) {
            "Screenshot is too small (${file.length()} bytes), likely blank: $screenshot"
        }
        return screenshot
    }

    private fun readScreenshot(path: Path): BufferedImage = ImageIO.read(path.toFile())
        ?: throw AssertionError("Unable to decode screenshot: $path")

    private fun inventoryIconRegion(image: BufferedImage): PixelRegion {
        val left = (image.width - INVENTORY_WIDTH) / 2
        val top = (image.height - INVENTORY_HEIGHT) / 2
        return PixelRegion(left + INVENTORY_SLOT_X, top + INVENTORY_SLOT_Y, ITEM_SIZE, ITEM_SIZE)
    }

    private fun altarIconRegion(image: BufferedImage): PixelRegion {
        val left = (image.width - ALTAR_WIDTH) / 2
        val top = (image.height - ALTAR_HEIGHT) / 2
        return PixelRegion(left + ALTAR_SLOT_X, top + ALTAR_SLOT_Y, ITEM_SIZE, ITEM_SIZE)
    }

    private fun hudHeartRegion(image: BufferedImage): PixelRegion =
        PixelRegion((image.width - HUD_WIDTH) / 2, image.height - HUD_BOTTOM_OFFSET, HUD_WIDTH, HUD_HEIGHT)

    private fun grayscaleToRedEvidence(before: BufferedImage, after: BufferedImage, region: PixelRegion): List<PixelEvidence> =
        pixelEvidence(before, after, region) { locked, unlocked ->
            locked.channelSpread <= GRAYSCALE_TOLERANCE &&
                unlocked.redDominance >= RED_DOMINANCE &&
                unlocked.red - locked.red >= COLOR_GAIN
        }

    private fun redToGrayscaleEvidence(before: BufferedImage, after: BufferedImage, region: PixelRegion): List<PixelEvidence> =
        pixelEvidence(before, after, region) { unlocked, locked ->
            unlocked.redDominance >= HUD_RED_DOMINANCE &&
                locked.channelSpread <= GRAYSCALE_TOLERANCE &&
                unlocked.red - locked.red >= HUD_COLOR_GAIN
        }

    private fun redPixels(image: BufferedImage, region: PixelRegion): List<PixelSample> = buildList {
        for (y in region.top until region.bottom) {
            for (x in region.left until region.right) {
                val color = Rgb.fromArgb(image.getRGB(x, y))
                if (color.redDominance >= RED_DOMINANCE) add(PixelSample(x, y, color))
            }
        }
    }

    private fun pixelEvidence(
        before: BufferedImage,
        after: BufferedImage,
        region: PixelRegion,
        matches: (Rgb, Rgb) -> Boolean,
    ): List<PixelEvidence> {
        check(before.width == after.width && before.height == after.height) { "Screenshot dimensions differ" }
        return buildList {
            for (y in region.top until region.bottom) {
                for (x in region.left until region.right) {
                    val first = Rgb.fromArgb(before.getRGB(x, y))
                    val second = Rgb.fromArgb(after.getRGB(x, y))
                    if (matches(first, second)) add(PixelEvidence(x, y, first, second))
                }
            }
        }
    }

    private data class PixelRegion(val left: Int, val top: Int, val width: Int, val height: Int) {
        val right: Int = left + width
        val bottom: Int = top + height
    }

    private data class PixelEvidence(val x: Int, val y: Int, val before: Rgb, val after: Rgb)

    private data class PixelSample(val x: Int, val y: Int, val color: Rgb)

    private data class Rgb(val red: Int, val green: Int, val blue: Int) {
        val channelSpread: Int = maxOf(abs(red - green), abs(red - blue), abs(green - blue))
        val redDominance: Int = red - maxOf(green, blue)

        companion object {
            fun fromArgb(argb: Int): Rgb = Rgb(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)
        }
    }

    companion object {
        private const val DYE_COLOR_COUNT = 16
        private const val RED_MASK = 1 shl 14
        private const val RENDER_TICKS = 3
        private const val MIN_SCREENSHOT_BYTES = 10_000
        private const val ITEM_SIZE = 16
        private const val INVENTORY_MENU_SLOT = 9
        private const val INVENTORY_WIDTH = 176
        private const val INVENTORY_HEIGHT = 166
        private const val INVENTORY_SLOT_X = 8
        private const val INVENTORY_SLOT_Y = 84
        private const val ALTAR_INPUT_SLOT = 0
        private const val ALTAR_WIDTH = AltarLayout.PANEL_WIDTH
        private const val ALTAR_HEIGHT = AltarLayout.PANEL_HEIGHT
        private val ALTAR_SLOT_X = AltarLayout.INPUT_SLOT.x
        private val ALTAR_SLOT_Y = AltarLayout.INPUT_SLOT.y
        private const val HUD_BOTTOM_OFFSET = 45
        private const val HUD_WIDTH = 100
        private const val HUD_HEIGHT = 20
        private const val GRAYSCALE_TOLERANCE = 8
        private const val RED_DOMINANCE = 24
        private const val COLOR_GAIN = 18
        private const val HUD_RED_DOMINANCE = 12
        private const val HUD_COLOR_GAIN = 8
        private const val REQUIRED_ICON_PIXELS = 8
        private const val REQUIRED_HUD_PIXELS = 6
    }
}
