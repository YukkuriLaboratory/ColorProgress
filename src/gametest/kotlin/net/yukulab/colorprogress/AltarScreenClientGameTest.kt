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
import net.yukulab.colorprogress.client.screen.AltarLayout
import net.yukulab.colorprogress.client.screen.AltarLayout.Rect
import net.yukulab.colorprogress.client.screen.AltarScreen
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.Color
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import kotlin.math.abs

/** Registered last: the runner aborts on first failure, so other suites must finish before altar pixel specs. */
class AltarScreenClientGameTest : FabricClientGameTest {
    private val failures = mutableListOf<String>()

    override fun runTest(context: ClientGameTestContext) {
        failures.clear()
        var originalWidth = 0
        var originalHeight = 0
        var originalScale = 0
        context.runOnClient(
            FailableConsumer { client ->
                originalWidth = client.window.width
                originalHeight = client.window.height
                originalScale = client.options.guiScale().get()
            },
        )
        try {
            context.input.resizeWindow(WINDOW_WIDTH, WINDOW_HEIGHT)
            context.worldBuilder().create().use {
                context.waitTicks(5)
                try {
                    scenario1(context)
                    scenario2(context)
                    scenario3(context)
                    scenario4(context)
                    scenario5(context)
                    scenario6(context)
                    scenario7(context)
                    scenarioPotionOfferedName(context)
                    scenario8(context)
                } finally {
                    state(context)
                    context.setScreen { null }
                    context.waitForScreen(null)
                }
            }
            context.waitForScreen(TitleScreen::class.java)
        } finally {
            context.input.resizeWindow(originalWidth, originalHeight)
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.guiScale().set(originalScale)
                    client.resizeGui()
                },
            )
        }
        check(failures.isEmpty()) { "Altar layout contract failures:\n${failures.joinToString("\n")}" }
    }

    private fun scenario1(context: ClientGameTestContext) {
        open(context)
        val image = screenshot(context, "S1-layout-locked")
        check(AltarLayout.INVENTORY_X == 27 && AltarLayout.PANEL_WIDTH - AltarLayout.INVENTORY_X - 9 * AltarLayout.SLOT_PITCH == 27)
        for (y in AltarLayout.INVENTORY_ROWS + AltarLayout.HOTBAR_Y) {
            expect("S1 left margin strip is panel background", image, Rect(2, y, 25, 16), 25 * 16, 25 * 16) { _, rgb ->
                rgb.value == PANEL_BACKGROUND
            }
            expect("S1 right margin strip is panel background", image, Rect(189, y, 25, 16), 25 * 16, 25 * 16) { _, rgb ->
                rgb.value == PANEL_BACKGROUND
            }
            expect("S1 centered inventory starts at margin end", image, Rect(AltarLayout.INVENTORY_X, y, 1, 16), 16, 16) { _, rgb ->
                rgb.value == 0x8B8B8B
            }
        }
        expect(
            "S1 inventory label has no pedestal tint",
            image,
            Rect(AltarLayout.INVENTORY_X, AltarLayout.INVENTORY_LABEL_Y - 9, 80, 9),
            0,
            0,
        ) {
                _,
                rgb,
            ->
            rgb.spread > 24
        }
        expect("S1 torii vermilion >=400", image, AltarLayout.TORII, minimum = 400) { _, rgb ->
            rgb.red > 150 && rgb.green in 30..110 && rgb.blue < 80
        }
        for (color in DyeColor.entries) {
            val rect = AltarLayout.pedestalRect(color)
            val target = Rgb(color.textureDiffuseColor)
            expect("S1 ${color.name} pedestal tint >=8", image, rect, minimum = 8) { point, rgb ->
                // Only the support layer: exclude the black top and transparent texture margins.
                val x = point.first - rect.x
                val y = point.second - rect.y
                supportPixel(x, y) && rgb.sameHue(target) && rgb.matchesTint(target, Rgb(support.getRGB(x, y)))
            }
            expectNoFlame("S1 ${color.name} locked", image, color)
        }
        expect("S1 sanpou gold >=20", image, AltarLayout.SANPOU, minimum = 20) { _, rgb ->
            rgb.red > 140 && rgb.green > 85 && rgb.red > rgb.blue + 50 && rgb.green > rgb.blue + 30
        }
        expect("S1 input white backing >=20", image, AltarLayout.INPUT_BACKING, minimum = 20) { _, rgb ->
            rgb.red >= 240 && rgb.green >= 240 && rgb.blue >= 240
        }
        for (y in AltarLayout.INVENTORY_ROWS + AltarLayout.HOTBAR_Y) {
            for (column in 0 until 9) {
                expect("S1 inventory row=$y column=$column backing >=240", image, AltarLayout.inventorySlot(column, y), 240) { _, rgb ->
                    rgb.spread <= 2 && rgb.red in 130..145
                }
            }
        }
    }

    private fun scenario2(context: ClientGameTestContext) {
        open(context)
        // Keep the offer button inactive in both captures; only the plaque should change.
        state(context, 1 shl DyeColor.LIGHT_BLUE.ordinal)
        val empty = screenshot(context, "S2-empty")
        setInput(context, true)
        val filled = screenshot(context, "S2-red-input")
        diff("S2 red color-name text appears >=8", empty, filled, AltarLayout.COLOR_NAME_ZONE, 8)
        setInput(context, true, DyeColor.LIGHT_BLUE)
        val lightBlue = screenshot(context, "S2-light-blue-input")
        expect("S2 light-blue plaque text drawn", lightBlue, AltarLayout.COLOR_NAME_ZONE, 8) { point, rgb ->
            rgb.value == 0xFFFFFF && rgb.value != Rgb(empty.getRGB(LEFT + point.first, TOP + point.second)).value
        }
        diff("S2 light-blue input backing unchanged", empty, lightBlue, AltarLayout.INPUT_BACKING, 0, 0, AltarLayout.INPUT_SLOT)
        diff("S2 light-blue offer button unchanged", empty, lightBlue, AltarLayout.OFFER_BUTTON, 0, 0)
        diff(
            "S2 light-blue inventory label unchanged",
            empty,
            lightBlue,
            Rect(AltarLayout.INVENTORY_X, AltarLayout.INVENTORY_LABEL_Y - 9, 80, 9),
            0,
            0,
        )
        setInput(context, false)
        val cleared = screenshot(context, "S2-cleared")
        diff("S2 empty text restores exactly", empty, cleared, AltarLayout.COLOR_NAME_ZONE, 0, 0)
    }

    private fun scenario3(context: ClientGameTestContext) {
        open(context)
        val locked = screenshot(context, "S3-all-locked")
        val unlockedColors = setOf(DyeColor.RED, DyeColor.BLUE)
        state(context, unlockedColors.sumOf { 1 shl it.ordinal })
        val unlocked = screenshot(context, "S3-red-blue-unlocked")
        expect("S3 LIGHT_BLUE has no RED contamination", unlocked, AltarLayout.pedestalRect(DyeColor.LIGHT_BLUE), 0, 0) { _, rgb ->
            rgb.isRed
        }
        for (color in DyeColor.entries) {
            val rect = AltarLayout.fireRect(color)
            if (color in unlockedColors) {
                diff("S3 ${color.name} flame appears >=8", locked, unlocked, rect, 8)
                expect("S3 ${color.name} flame hue >=8", unlocked, rect, 8) { _, rgb ->
                    if (color == DyeColor.RED) rgb.red > maxOf(rgb.green, rgb.blue) + 24 else rgb.blue > maxOf(rgb.red, rgb.green) + 24
                }
            } else {
                expectNoFlame("S3 ${color.name} locked", unlocked, color)
                diff("S3 ${color.name} locked flame unchanged", locked, unlocked, rect, 0, 0)
            }
        }
        state(context)
        val relocked = screenshot(context, "S3-relocked")
        for (color in unlockedColors) {
            expectNoFlame("S3 ${color.name} relocked", relocked, color)
            diff("S3 ${color.name} flame removed exactly", locked, relocked, AltarLayout.fireRect(color), 0, 0)
        }
    }

    private fun scenario4(context: ClientGameTestContext) {
        open(context)
        val baseline = screenshot(context, "S4-before-hover")
        val pedestal = AltarLayout.pedestalRect(DyeColor.MAGENTA)
        val tooltip = Rect(pedestal.x + 16, pedestal.y - 8, 160, 50)
        cursor(context, pedestal.x + 4, pedestal.y + 4)
        val locked = screenshot(context, "S4-locked-hover")
        diff("S4 locked tooltip background >700", baseline, locked, tooltip, 701)
        expect("S4 locked tooltip text >30", locked, tooltip, 31) { point, rgb ->
            rgb.red > 220 && rgb.spread < 8 && rgb.value != Rgb(baseline.getRGB(LEFT + point.first, TOP + point.second)).value
        }
        expect("S4 locked tooltip has no completion red", locked, tooltip, 0, 0) { point, rgb ->
            rgb.isRed && !Rgb(baseline.getRGB(LEFT + point.first, TOP + point.second)).isRed
        }
        state(context, 1 shl DyeColor.MAGENTA.ordinal)
        val unlocked = screenshot(context, "S4-unlocked-hover")
        expect("S4 unlocked completion line red >=8", unlocked, tooltip, 8) { point, rgb ->
            rgb.isRed && !Rgb(locked.getRGB(LEFT + point.first, TOP + point.second)).isRed
        }
        state(context)
        cursor(context, -LEFT, -TOP)
        val exited = screenshot(context, "S4-hover-exited")
        diff("S4 tooltip removed on exit exactly", baseline, exited, tooltip, 0, 0)
    }

    private fun scenario5(context: ClientGameTestContext) {
        open(context)
        state(context, offeredCount = 2)
        val baseline = screenshot(context, "S5-before-click")
        clickPedestal(context)
        val two = screenshot(context, "S5-overlay-two-items")
        diff("S5 click opens overlay >=400", baseline, two, AltarLayout.OVERLAY, 400)
        clickPedestal(context)
        val closed = screenshot(context, "S5-overlay-closed")
        diff("S5 second click closes overlay exactly", baseline, closed, AltarLayout.OVERLAY, 0, 0)
        state(context)
        val emptyBaseline = screenshot(context, "S5-before-empty-click")
        clickPedestal(context)
        val zero = screenshot(context, "S5-overlay-zero-items")
        diff("S5 empty list still opens overlay >=400", emptyBaseline, zero, AltarLayout.OVERLAY, 400)
        diff("S5 two offered icons and names differ from zero >=32", zero, two, AltarLayout.OVERLAY_CONTENT, 32)
    }

    private fun scenario6(context: ClientGameTestContext) {
        open(context)
        state(context, offeredCount = 9)
        clickPedestal(context)
        val top = screenshot(context, "S6-nine-top")
        val content = AltarLayout.OVERLAY_CONTENT
        val icons = Rect(content.x, content.y, 16, content.height)
        val track = Rect(content.right - 3, content.y, 3, content.height)
        expect("S6 oldest emerald absent initially", top, icons, 0, 0) { _, rgb -> rgb.green > rgb.red + 35 && rgb.green > rgb.blue + 20 }
        expect("S6 scrollbar present for nine", top, track, 20) { _, rgb -> rgb.value == 0x373737 }
        fun scroll(amount: Double): BufferedImage {
            cursor(context, content.x + 5, content.y + 5)
            context.input.scroll(amount)
            cursor(context, -LEFT, -TOP)
            return screenshot(context, "S6-scroll-$amount")
        }
        val bottom = scroll(-100.0)
        expect("S6 oldest emerald present at bottom", bottom, icons, 15) { _, rgb -> rgb.green > rgb.red + 35 && rgb.green > rgb.blue + 20 }
        diff("S6 bottom clamp idempotent", bottom, scroll(-100.0), AltarLayout.OVERLAY, 0, 0)
        diff("S6 top clamp restores newest", top, scroll(100.0), AltarLayout.OVERLAY, 0, 0)
        diff("S6 top clamp idempotent", top, scroll(100.0), AltarLayout.OVERLAY, 0, 0)
        context.input.scroll(-100.0)
        context.waitTicks(3)
        diff("S6 outside wheel ignored", top, screenshot(context, "S6-outside-wheel"), AltarLayout.OVERLAY, 0, 0)
        state(context, offeredCount = 2)
        val short = screenshot(context, "S6-two-no-scrollbar")
        expect("S6 scrollbar absent for two", short, track, 0, 0) { _, rgb -> rgb.value == 0x373737 }
    }

    private fun scenario7(context: ClientGameTestContext) {
        open(context)
        val rect = AltarLayout.pedestalRect(DyeColor.BLACK)
        check(AltarLayout.OVERLAY.contains(rect.x + 4, rect.y + 4)) { "BLACK click must be covered by overlay" }
        val baseline = screenshot(context, "S7-covered-baseline")
        clickPedestal(context, DyeColor.BLACK)
        diff("S7 covered pedestal opens", baseline, screenshot(context, "S7-covered-open"), AltarLayout.OVERLAY, 400)
        clickPedestal(context, DyeColor.BLACK)
        diff("S7 covered pedestal closes and restores", baseline, screenshot(context, "S7-covered-close"), AltarLayout.OVERLAY, 0, 0)
    }

    private fun scenarioPotionOfferedName(context: ClientGameTestContext) {
        open(context)
        val potionName = mapOf("minecraft:potion" to Component.translatable("item.minecraft.potion.effect.healing"))
        state(context, offeredNames = potionName, potionOnly = true)
        clickPedestal(context)
        val named = screenshot(context, "S9-potion-name-overlay")
        state(context, potionOnly = true)
        val generic = screenshot(context, "S9-generic-potion-overlay")
        val text = Rect(AltarLayout.OVERLAY_CONTENT.x + AltarLayout.SLOT_PITCH, AltarLayout.OVERLAY_CONTENT.y, 120, 10)
        expect("S9 potion display name drawn >=24", named, text, 24) { _, rgb -> rgb.value == 0x404040 }
        diff("S9 potion name differs from generic name >=24", generic, named, text, 24)
        state(context, potionOnly = true, offeredTint = HEALING_TINT)
        val tinted = screenshot(context, "S9-tinted-potion-overlay")
        val icon = Rect(AltarLayout.OVERLAY_CONTENT.x, AltarLayout.OVERLAY_CONTENT.y, 16, 16)
        expect("S9 tinted bottle liquid is healing red >=36", tinted, icon, 36) { _, rgb ->
            rgb.red > maxOf(rgb.green, rgb.blue) + 24
        }
        expect("S9 generic bottle liquid is water blue >=36", generic, icon, 36) { _, rgb ->
            rgb.blue > 150 && rgb.blue > rgb.red + 30
        }
        diff("S9 tint changes the bottle liquid >=30", generic, tinted, icon, 30)
        clickPedestal(context)
        state(context)
    }

    private fun scenario8(context: ClientGameTestContext) {
        try {
            context.input.resizeWindow(854, 480)
            open(context, 2)
            var left = 0
            var top = 0
            context.runOnClient(
                FailableConsumer { client ->
                    val screen = client.gui.screen() as AltarScreen
                    left = screen.javaClass.superclass.getDeclaredField("leftPos").apply { isAccessible = true }.getInt(screen)
                    top = screen.javaClass.superclass.getDeclaredField("topPos").apply { isAccessible = true }.getInt(screen)
                    val fits =
                        left >= 0 && top >= 0 && left + AltarLayout.PANEL_WIDTH <= screen.width &&
                            top + AltarLayout.PANEL_HEIGHT <= screen.height
                    println(
                        "Altar ${if (fits) "PASS" else "FAIL"} S8 viewport=${screen.width}x${screen.height} panel=($left,$top,${AltarLayout.PANEL_WIDTH},${AltarLayout.PANEL_HEIGHT})",
                    )
                    if (!fits) failures += "S8 panel outside 427x240 viewport: top=$top"
                    val expected = listOf(AltarLayout.INPUT_SLOT) + (AltarLayout.INVENTORY_ROWS + AltarLayout.HOTBAR_Y).flatMap { y ->
                        (0 until 9).map { AltarLayout.inventorySlot(it, y) }
                    }
                    check(screen.menu.slots.map { it.x to it.y } == expected.map { it.x to it.y }) { "Menu slots differ from layout" }
                },
            )
            val file = context.takeScreenshot(
                TestScreenshotOptions.of(
                    "altar-S8-240px",
                ).withDestinationDir(FabricLoader.getInstance().gameDir.resolve("../../../build").normalize()),
            ).toFile()
            val image = ImageIO.read(file)
            for (column in 0 until 9) {
                val slot = AltarLayout.inventorySlot(column, AltarLayout.HOTBAR_Y)
                val count = pixels(slot).count { (x, y) ->
                    val px = (left + x) * 2
                    val py = (top + y) * 2
                    px in 0 until image.width && py in 0 until image.height && Rgb(image.getRGB(px, py)).value == 0x8B8B8B
                }
                println("Altar ${if (count >= 240) "PASS" else "FAIL"} S8 hotbar column=$column backing=$count RGB=(139,139,139)")
                if (count < 240) failures += "S8 clipped hotbar column=$column backing=$count"
            }
        } finally {
            context.input.resizeWindow(WINDOW_WIDTH, WINDOW_HEIGHT)
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.guiScale().set(1)
                    client.resizeGui()
                },
            )
        }
    }

    private fun open(context: ClientGameTestContext, scale: Int = 1) {
        context.setScreen {
            val client = Minecraft.getInstance()
            client.options.guiScale().set(scale)
            client.resizeGui()
            val inventory = checkNotNull(client.player).inventory
            inventory.clearContent()
            AltarScreen(AltarMenu(1, inventory), inventory, Component.literal("Altar"))
        }
        context.waitForScreen(AltarScreen::class.java)
        cursor(context, -LEFT, -TOP)
        state(context)
    }

    private fun state(
        context: ClientGameTestContext,
        mask: Int = 0,
        offeredCount: Int = 0,
        offeredNames: Map<String, Component> = emptyMap(),
        potionOnly: Boolean = false,
        offeredTint: Int? = null,
    ) {
        context.runOnClient(
            FailableConsumer {
                val offered = List(16) { index -> offeredFor(index, offeredCount, potionOnly) }
                val counts = List(16) { if (mask and (1 shl it) != 0) 30 else offered[it].size }
                val names = List(16) { index -> if (index == DyeColor.PINK.ordinal) offeredNames else emptyMap() }
                val tints = List(16) { index ->
                    if (index == DyeColor.PINK.ordinal && offeredTint != null) mapOf("minecraft:potion" to offeredTint) else emptyMap()
                }
                ClientUnlockState.update(mask, counts, List(16) { 30 }, offered, offeredNames = names, offeredTints = tints)
            },
        )
        context.waitTicks(3)
    }

    private fun offeredFor(index: Int, offeredCount: Int, potionOnly: Boolean): List<Identifier> {
        if (index != DyeColor.PINK.ordinal) return emptyList()
        if (potionOnly) return listOf(Identifier.parse("minecraft:potion"))
        return if (offeredCount > 2) {
            (listOf("emerald") + List(8) { "pink_concrete" }).map { Identifier.parse("minecraft:$it") }
        } else {
            listOf(Identifier.parse("minecraft:pink_wool"), Identifier.parse("minecraft:pink_concrete")).take(offeredCount)
        }
    }

    private fun setInput(context: ClientGameTestContext, filled: Boolean, color: DyeColor = DyeColor.RED) {
        context.runOnClient(
            FailableConsumer { client ->
                val screen = client.gui.screen() as AltarScreen
                screen.menu.getSlot(0).set(if (filled) ItemStack(Items.WOOL.pick(color)) else ItemStack.EMPTY)
            },
        )
        context.waitTicks(3)
    }

    private fun cursor(context: ClientGameTestContext, x: Int, y: Int) {
        context.input.setCursorPos((LEFT + x).toDouble(), (TOP + y).toDouble())
        context.waitTicks(3)
    }

    private fun clickPedestal(context: ClientGameTestContext, color: DyeColor = DyeColor.PINK) {
        val rect = AltarLayout.pedestalRect(color)
        cursor(context, rect.x + 4, rect.y + 4)
        context.input.pressMouse(0)
        cursor(context, -LEFT, -TOP)
    }

    private fun expectNoFlame(label: String, image: BufferedImage, color: DyeColor) {
        expect("$label has no colored flame", image, AltarLayout.fireRect(color), 0, 0) { point, rgb ->
            AltarLayout.pedestalIndexAt(point.first, point.second) == null && rgb.spread > 24
        }
    }

    private fun expect(
        label: String,
        image: BufferedImage,
        rect: Rect,
        minimum: Int,
        maximum: Int = Int.MAX_VALUE,
        matches: (Pair<Int, Int>, Rgb) -> Boolean,
    ) {
        val samples = pixels(rect).filter { matches(it, Rgb(image.getRGB(LEFT + it.first, TOP + it.second))) }
        evidence(label, rect, samples, image, image, samples.size in minimum..maximum)
    }

    private fun diff(
        label: String,
        before: BufferedImage,
        after: BufferedImage,
        rect: Rect,
        minimum: Int,
        maximum: Int = Int.MAX_VALUE,
        exclude: Rect? = null,
    ) {
        val samples = pixels(rect).filter {
            exclude?.contains(it.first, it.second) != true &&
                before.getRGB(LEFT + it.first, TOP + it.second) != after.getRGB(LEFT + it.first, TOP + it.second)
        }
        evidence(label, rect, samples, before, after, samples.size in minimum..maximum)
    }

    private fun evidence(
        label: String,
        rect: Rect,
        samples: List<Pair<Int, Int>>,
        before: BufferedImage,
        after: BufferedImage,
        passed: Boolean,
    ) {
        val rgb = samples.ifEmpty { listOf(rect.x to rect.y) }.take(3).map { (x, y) ->
            "(${LEFT + x},${TOP + y}):${Rgb(before.getRGB(LEFT + x, TOP + y))}->${Rgb(after.getRGB(LEFT + x, TOP + y))}"
        }
        val message = "$label panel=$rect absolute=(${LEFT + rect.x},${TOP + rect.y}) transitions/count=${samples.size} RGB=$rgb"
        println("Altar ${if (passed) "PASS" else "FAIL"} $message")
        if (!passed) failures += message
    }

    private fun pixels(rect: Rect): List<Pair<Int, Int>> = buildList {
        for (y in rect.y until rect.bottom) for (x in rect.x until rect.right) add(x to y)
    }

    private fun supportPixel(x: Int, y: Int): Boolean = (support.getRGB(x, y) ushr 24) > 200 && (cap.getRGB(x, y) ushr 24) == 0

    private fun screenshot(context: ClientGameTestContext, name: String): BufferedImage {
        val file = context.takeScreenshot(
            TestScreenshotOptions.of("altar-$name")
                .withDestinationDir(FabricLoader.getInstance().gameDir.resolve("../../../build").normalize())
                .disableCounterPrefix(),
        ).toFile()
        check(file.isFile && file.length() > 10_000) { "Invalid screenshot: $file" }
        val image = checkNotNull(ImageIO.read(file))
        check(image.width == WINDOW_WIDTH && image.height == WINDOW_HEIGHT) { "Unexpected screenshot size: ${image.width}x${image.height}" }
        return image
    }

    private data class Rgb(val argb: Int) {
        val value = argb and 0xFFFFFF
        val red = value shr 16 and 255
        val green = value shr 8 and 255
        val blue = value and 255
        val spread = maxOf(red, green, blue) - minOf(red, green, blue)
        val isRed = red > 150 && red > maxOf(green, blue) + 40

        fun matchesTint(target: Rgb, layer: Rgb): Boolean = abs(red - target.red * layer.red / 255) <= 24 &&
            abs(green - target.green * layer.green / 255) <= 24 &&
            abs(blue - target.blue * layer.blue / 255) <= 24

        fun sameHue(target: Rgb): Boolean {
            val actual = Color.RGBtoHSB(red, green, blue, null)
            val expected = Color.RGBtoHSB(target.red, target.green, target.blue, null)
            if (expected[1] < 0.18f) return actual[1] < 0.2f && abs(actual[2] - expected[2]) < 0.22f
            val distance = abs(actual[0] - expected[0])
            return minOf(distance, 1f - distance) < 0.09f && actual[1] > 0.2f && actual[2] > 0.08f
        }

        override fun toString(): String = "($red,$green,$blue)"
    }

    companion object {
        private const val HEALING_TINT = 0xF82423
        private const val WINDOW_WIDTH = 960
        private const val WINDOW_HEIGHT = 540
        private const val LEFT = (WINDOW_WIDTH - AltarLayout.PANEL_WIDTH) / 2
        private const val TOP = (WINDOW_HEIGHT - AltarLayout.PANEL_HEIGHT) / 2
        private const val PANEL_BACKGROUND = 0xC6C6C6
        private val support = texture("ui_daiza1")
        private val cap = texture("ui_daiza0")

        private fun texture(name: String): BufferedImage = checkNotNull(
            AltarScreenClientGameTest::class.java.getResourceAsStream("/assets/colorprogress/textures/gui/$name.png"),
        ).use { checkNotNull(ImageIO.read(it)) }
    }
}
