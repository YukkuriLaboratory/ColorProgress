package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.network.ColorAssignmentSync
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelSample
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

class GuiItemOverrideClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { singleplayer ->
            fun syncOverride(color: DyeColor?) {
                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        if (color == null) ColorOverrides.remove(RED_WOOL_ID) else ColorOverrides.set(RED_WOOL_ID, color)
                        ColorAssignmentSync.broadcast(server)
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                context.waitTicks(RENDER_TICKS)
            }

            fun syncInventory(stack: ItemStack) {
                singleplayer.server.runOnServer(
                    FailableConsumer {
                        val player = singleplayer.connection.serverPlayer
                        player.inventoryMenu.getSlot(INVENTORY_MENU_SLOT).set(stack)
                        player.inventoryMenu.broadcastChanges()
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
            }

            try {
                syncOverride(null)
                context.runOnClient(
                    FailableConsumer { client ->
                        client.options.guiScale().set(1)
                        client.resizeGui()
                    },
                )
                context.setScreen {
                    val player = checkNotNull(Minecraft.getInstance().player)
                    player.inventoryMenu.getSlot(INVENTORY_MENU_SLOT).set(ItemStack(Items.WOOL.pick(DyeColor.RED)))
                    InventoryScreen(player)
                }
                context.waitForScreen(InventoryScreen::class.java)

                val original = capture(context, "inventory-original", ALL_COLORS)
                val samples = redSamples(original, inventoryIconRegion(original))
                val baselineRed = capture(context, "baseline-red", RED_MASK)
                val baselineBlue = capture(context, "baseline-blue", BLUE_MASK)
                verify("step 1 baseline RED restored", samples, baselineRed, false, failures)
                verify("step 1 baseline BLUE gray", samples, baselineBlue, true, failures)
                check(failures.isEmpty()) { failures.joinToString("; ") }

                syncOverride(DyeColor.BLUE)
                context.runOnClient(
                    FailableConsumer {
                        check(ColorOverrides.colorFor(RED_WOOL_ID) == DyeColor.BLUE) { "BLUE override was not synchronized" }
                    },
                )
                val overrideRed = capture(context, "override-red", RED_MASK)
                verify("step 2 override BLUE / RED mask must be gray", samples, overrideRed, true, failures)
                val overrideBlue = capture(context, "override-blue", BLUE_MASK)
                verify("step 2 override BLUE / BLUE mask must restore", samples, overrideBlue, false, failures)

                context.setScreen { null }
                context.waitForScreen(null)
                singleplayer.server.runOnServer(
                    FailableConsumer {
                        val player = singleplayer.connection.serverPlayer
                        player.inventory.setItem(HOTBAR_SLOT, ItemStack(Items.WOOL.pick(DyeColor.RED)))
                        player.inventoryMenu.broadcastChanges()
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                val hotbarOriginal = capture(context, "hotbar-original", ALL_COLORS)
                val hotbarSamples = redSamples(hotbarOriginal, hotbarIconRegion(hotbarOriginal))
                val hotbarBlue = capture(context, "hotbar-blue", BLUE_MASK)
                verify("step 3 hotbar BLUE mask must restore", hotbarSamples, hotbarBlue, false, failures)
                val hotbarRed = capture(context, "hotbar-red", RED_MASK)
                verify("step 3 hotbar RED mask must be gray", hotbarSamples, hotbarRed, true, failures)

                val hygieneItems = listOf(Items.WOOL.pick(DyeColor.RED), Items.WOOL.pick(DyeColor.BLUE), Items.EMERALD)
                hygieneItems.forEachIndexed { index, item ->
                    syncInventory(ItemStack(item))
                    context.setScreen { InventoryScreen(checkNotNull(Minecraft.getInstance().player)) }
                    context.waitForScreen(InventoryScreen::class.java)
                    val occupied = capture(context, "frame-hygiene-occupied-$index", ALL_COLORS)
                    val colored = slotSamples(occupied).count { it.color.channelSpread > 2 }
                    check(colored >= REQUIRED_PIXELS) { "Frame hygiene cycle $index did not render its item: colored=$colored" }
                    context.setScreen { null }
                    context.waitForScreen(null)
                    context.waitTicks(RENDER_TICKS)
                }
                syncInventory(ItemStack.EMPTY)
                applyMask(context, 0)
                context.setScreen {
                    val player = checkNotNull(Minecraft.getInstance().player)
                    check(player.inventoryMenu.getSlot(INVENTORY_MENU_SLOT).item.isEmpty)
                    InventoryScreen(player)
                }
                context.waitForScreen(InventoryScreen::class.java)
                val empty = capture(context, "frame-hygiene-empty", 0)
                val emptySamples = slotSamples(empty)
                val colored = emptySamples.filter { it.color.channelSpread > 2 }
                val evidence = "frame hygiene after 3 open/close cycles: mask=0, samples=${emptySamples.size}, " +
                    "colored=${colored.size}, RGB=${emptySamples.take(8)}, leaks=${colored.take(8)}"
                println("ColorProgress gui-override evidence: $evidence")
                if (colored.isNotEmpty()) failures += evidence
            } finally {
                try {
                    syncOverride(null)
                } finally {
                    applyMask(context, 0)
                    context.setScreen { null }
                    context.waitForScreen(null)
                }
            }
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { failures.joinToString("; ") }
    }

    private fun applyMask(context: ClientGameTestContext, mask: Int) {
        context.runOnClient(
            FailableConsumer { ClientUnlockState.update(mask, List(16) { 0 }, List(16) { 16 }) },
        )
        context.waitTicks(RENDER_TICKS)
    }

    private fun capture(context: ClientGameTestContext, name: String, mask: Int): BufferedImage {
        applyMask(context, mask)
        return readScreenshot(takeScreenshot(context, "gui-override-$name"))
    }

    private fun verify(
        name: String,
        samples: List<PixelSample>,
        image: BufferedImage,
        expectGray: Boolean,
        failures: MutableList<String>,
    ) {
        val gray = samples.count { Rgb.fromArgb(image.getRGB(it.x, it.y)).channelSpread <= 2 }
        val restored = samples.count { Rgb.fromArgb(image.getRGB(it.x, it.y)).maxChannelDifference(it.color) <= 8 }
        val red = samples.count {
            val rgb = Rgb.fromArgb(image.getRGB(it.x, it.y))
            rgb.red - maxOf(rgb.green, rgb.blue) >= RED_DOMINANCE
        }
        val examples = samples.take(8).map { "$it -> ${Rgb.fromArgb(image.getRGB(it.x, it.y))}" }
        val evidence = "$name: samples=${samples.size}, gray=$gray, restored=$restored, red=$red, RGB=$examples"
        println("ColorProgress gui-override evidence: $evidence")
        val matches = if (expectGray) gray == samples.size else restored >= samples.size * 0.95 && red >= REQUIRED_PIXELS
        if (samples.size < REQUIRED_PIXELS || !matches) failures += evidence
    }

    private fun redSamples(image: BufferedImage, region: PixelRegion): List<PixelSample> = buildList {
        for (y in region.top until region.top + ITEM_SIZE) {
            for (x in region.left until region.left + ITEM_SIZE) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                if (rgb.red - maxOf(rgb.green, rgb.blue) >= RED_DOMINANCE) add(PixelSample(x, y, rgb))
            }
        }
    }

    private fun inventoryIconRegion(image: BufferedImage): PixelRegion =
        PixelRegion((image.width - INVENTORY_WIDTH) / 2 + INVENTORY_SLOT_X, (image.height - INVENTORY_HEIGHT) / 2 + INVENTORY_SLOT_Y)

    private fun slotSamples(image: BufferedImage): List<PixelSample> = buildList {
        val region = inventoryIconRegion(image)
        for (y in region.top until region.top + ITEM_SIZE) {
            for (x in region.left until region.left + ITEM_SIZE) {
                add(PixelSample(x, y, Rgb.fromArgb(image.getRGB(x, y))))
            }
        }
    }

    private fun hotbarIconRegion(image: BufferedImage): PixelRegion =
        PixelRegion(image.width / 2 - HOTBAR_HALF_WIDTH + HOTBAR_ICON_INSET, image.height - HOTBAR_ICON_BOTTOM)

    private data class PixelRegion(val left: Int, val top: Int)

    companion object {
        private val RED_WOOL_ID = Identifier.withDefaultNamespace("red_wool")
        private val RED_MASK = 1 shl DyeColor.RED.ordinal
        private val BLUE_MASK = 1 shl DyeColor.BLUE.ordinal
        private const val ALL_COLORS = 65535
        private const val RENDER_TICKS = 3
        private const val INVENTORY_MENU_SLOT = 9
        private const val INVENTORY_WIDTH = 176
        private const val INVENTORY_HEIGHT = 166
        private const val INVENTORY_SLOT_X = 8
        private const val INVENTORY_SLOT_Y = 84
        private const val ITEM_SIZE = 16
        private const val HOTBAR_SLOT = 0
        private const val HOTBAR_HALF_WIDTH = 91
        private const val HOTBAR_ICON_INSET = 3
        private const val HOTBAR_ICON_BOTTOM = 19
        private const val RED_DOMINANCE = 24
        private const val REQUIRED_PIXELS = 8
    }
}
