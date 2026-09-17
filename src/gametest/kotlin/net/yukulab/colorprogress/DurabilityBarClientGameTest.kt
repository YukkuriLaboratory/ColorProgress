package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.DyedItemColor
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelSample
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

class DurabilityBarClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { singleplayer ->
            singleplayer.server.runOnServer(
                FailableConsumer {
                    val stack = ItemStack(Items.LEATHER_CHESTPLATE)
                    stack.set(DataComponents.DYED_COLOR, DyedItemColor(0xFF0000))
                    stack.damageValue = stack.maxDamage / 10
                    val player = singleplayer.connection.serverPlayer
                    player.inventory.setItem(0, stack)
                    player.inventoryMenu.broadcastChanges()
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    ColorOverrides.applySynced(mapOf(Identifier.withDefaultNamespace("leather_chestplate") to DyeColor.RED))
                    check(ColorLookup.colorOf(checkNotNull(client.player).inventory.getItem(0)) == DyeColor.RED)
                    client.options.guiScale().set(1)
                    client.resizeGui()
                },
            )
            try {
                context.setScreen { InventoryScreen(checkNotNull(Minecraft.getInstance().player)) }
                context.waitForScreen(InventoryScreen::class.java)
                val original = capture(context, "original", 65535)
                val left = (original.width - 176) / 2 + 8
                val top = (original.height - 166) / 2 + 142
                val bar = samples(original, left + 2, top + 13, 12, 1).filter {
                    it.color.green - maxOf(it.color.red, it.color.blue) > 40
                }
                val icon = samples(original, left, top, 16, 12).filter {
                    it.color.red - maxOf(it.color.green, it.color.blue) > 40
                }
                check(bar.size >= 8 && icon.size >= 8) { "Missing fixture pixels: bar=$bar icon=$icon" }
                val green = capture(context, "green", 1 shl DyeColor.GREEN.ordinal)
                val red = capture(context, "red", 1 shl DyeColor.RED.ordinal)
                verify("bar GREEN", bar, green, false, failures)
                verify("bar RED", bar, red, true, failures)
                verify("icon GREEN", icon, green, true, failures)
                verify("icon RED", icon, red, false, failures)
                verifyOverlays(context, failures)
            } finally {
                context.runOnClient(FailableConsumer { ColorOverrides.applySynced(emptyMap()) })
                context.runOnClient(FailableConsumer { ClientUnlockState.update(0, List(16) { 0 }, List(16) { 16 }) })
                context.setScreen { null }
                context.waitForScreen(null)
            }
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { failures.joinToString("; ") }
    }

    private fun verifyOverlays(context: ClientGameTestContext, failures: MutableList<String>) {
        context.runOnClient(
            FailableConsumer { client ->
                ColorOverrides.applySynced(
                    mapOf(
                        Identifier.withDefaultNamespace("leather_chestplate") to DyeColor.BLUE,
                        Identifier.withDefaultNamespace("red_wool") to DyeColor.BLUE,
                    ),
                )
                checkNotNull(client.player).cooldowns.addCooldown(ItemStack(Items.WOOL.pick(DyeColor.RED)), 100000)
            },
        )
        try {
            context.setScreen { DecorationScreen(false) }
            context.waitForScreen(DecorationScreen::class.java)
            val plain = capture(context, "overlay-plain", 65535)
            context.setScreen { DecorationScreen(true) }
            val original = capture(context, "overlay-original", 65535)
            val count = samples(original, 40, 49, 18, 8).filter {
                it.color.red - maxOf(it.color.green, it.color.blue) > 60 &&
                    it.color.maxChannelDifference(Rgb.fromArgb(plain.getRGB(it.x, it.y))) > 20
            }
            val cooldown = samples(original, 80, 44, 16, 12).filter {
                it.color.channelSpread > 30 && it.color.maxChannelDifference(Rgb.fromArgb(plain.getRGB(it.x, it.y))) > 30
            }
            check(count.size >= 8 && cooldown.size >= 8) { "Missing overlays: count=$count cooldown=$cooldown" }
            val blue = capture(context, "overlay-blue", 1 shl DyeColor.BLUE.ordinal)
            val red = capture(context, "overlay-red", 1 shl DyeColor.RED.ordinal)
            verify("count BLUE", count, blue, true, failures)
            verify("count RED", count, red, false, failures)
            verify("cooldown BLUE", cooldown, blue, true, failures)
        } finally {
            context.runOnClient(
                FailableConsumer { client ->
                    checkNotNull(client.player).cooldowns.removeCooldown(Identifier.withDefaultNamespace("red_wool"))
                },
            )
        }
    }

    private class DecorationScreen(private val decorations: Boolean) : Screen(Component.literal("Decoration regression")) {
        private val armor = ItemStack(Items.LEATHER_CHESTPLATE).apply {
            set(DataComponents.DYED_COLOR, DyedItemColor(0xFF0000))
        }
        private val wool = ItemStack(Items.WOOL.pick(DyeColor.RED))

        override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
            graphics.fill(0, 0, width, height, 0xFF303030.toInt())
            graphics.item(armor, 40, 40)
            graphics.item(wool, 80, 40)
            if (decorations) {
                graphics.itemDecorations(font, armor, 40, 40, "\u00a7c8")
                graphics.itemDecorations(font, wool, 80, 40)
            }
        }
    }

    private fun capture(context: ClientGameTestContext, name: String, mask: Int): BufferedImage {
        context.runOnClient(FailableConsumer { ClientUnlockState.update(mask, List(16) { 0 }, List(16) { 16 }) })
        context.waitTicks(3)
        return readScreenshot(takeScreenshot(context, "durability-$name"))
    }

    private fun samples(image: BufferedImage, left: Int, top: Int, width: Int, height: Int): List<PixelSample> = buildList {
        for (y in top until top + height) {
            for (x in left until left + width) add(PixelSample(x, y, Rgb.fromArgb(image.getRGB(x, y))))
        }
    }

    private fun verify(name: String, samples: List<PixelSample>, image: BufferedImage, gray: Boolean, failures: MutableList<String>) {
        val matches = samples.count {
            val rgb = Rgb.fromArgb(image.getRGB(it.x, it.y))
            if (gray) {
                rgb.channelSpread <= 2
            } else if (name.startsWith("count")) {
                rgb.red - maxOf(rgb.green, rgb.blue) >= 60
            } else if (name.startsWith("bar")) {
                rgb.green - maxOf(rgb.red, rgb.blue) >= 80
            } else {
                rgb.maxChannelDifference(it.color) <= 8
            }
        }
        val evidence = "$name: matches=$matches/${samples.size}, RGB=" + samples.take(3).map {
            "$it -> ${Rgb.fromArgb(image.getRGB(it.x, it.y))}"
        }
        println("ColorProgress durability evidence: $evidence")
        if (matches != samples.size) failures += evidence
    }
}
