package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.item.ItemStack
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage

/**
 * The two things a person sees when they start a new singleplayer world: the one starter altar is in their inventory
 * the moment they are in the world (nothing is placed or given by the test), and the altar item is drawn with its real
 * model, in the hotbar, in the inventory screen and in the hand, instead of the purple-black missing model.
 *
 * The world is created the way a player does it (the default new world), the handout is the real JOIN handler, and the
 * pixels are judged with the Iris shaders off and on (every color unlocked, so the grayscale cannot hide a missing
 * texture).
 */
class StarterAltarClientGameTest : FabricClientGameTest {
    private companion object {
        const val HOTBAR_SLOT_0_MENU_INDEX = 36
        const val MIN_TORII_ICON_PIXELS = 8
        const val MIN_TORII_HAND_PIXELS = 1000
    }

    private val failures = mutableListOf<String>()

    override fun runTest(context: ClientGameTestContext) {
        failures.clear()
        GameTestBaseline.handOutStarterAltar = true
        context.worldBuilder().create().use { world ->
            try {
                context.runOnClient(
                    FailableConsumer { client ->
                        client.options.fov().set(70)
                        client.options.bobView().set(false)
                        client.options.guiScale().set(1)
                        client.resizeGui()
                    },
                )
                world.server.runOnServer(
                    FailableConsumer { server ->
                        val source = server.createCommandSourceStack()
                        server.commands.performPrefixedCommand(source, "time set noon")
                        server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                        server.commands.performPrefixedCommand(source, "weather clear")
                    },
                )
                context.waitTick()
                world.connection.waitForClientboundPackets()
                world.connection.waitForChunksRender()
                context.waitTicks(20)
                joinHandedOutExactlyOneAltar(context, world)
                altarIsDrawn(context, world, shadersOn = false)
                altarIsDrawn(context, world, shadersOn = true)
            } finally {
                context.setScreen { null }
                context.waitForScreen(null)
            }
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { "Starter altar failures:\n${failures.joinToString("\n")}" }
    }

    private fun altarCount(stack: ItemStack) = if (stack.`is`(ModBlocks.ALTAR_ITEM)) stack.count else 0

    private fun joinHandedOutExactlyOneAltar(context: ClientGameTestContext, world: TestSingleplayerContext) {
        val server = world.server.computeOnServer(
            FailableFunction { server ->
                val player = world.connection.serverPlayer
                val slots = (0 until player.inventory.containerSize).filter { altarCount(player.inventory.getItem(it)) > 0 }
                val total = slots.sumOf { altarCount(player.inventory.getItem(it)) }
                "altars=$total slots=$slots mode=${player.gameMode.gameModeForPlayer} " +
                    "granted=${ColorProgressState.get(server).starterAltarGranted} altarPos=${ColorProgressState.get(server).altarPos}"
            },
        )
        println("ColorProgress new world altar evidence: server $server")
        if (!server.startsWith("altars=1 slots=[") || !server.contains("granted=true") || !server.endsWith("altarPos=null")) {
            failures += "new world handout on the server: $server"
        }
        val client = context.computeOnClient(
            FailableFunction { mc ->
                val inventory = checkNotNull(mc.player).inventory
                val slots = (0 until inventory.containerSize).filter { altarCount(inventory.getItem(it)) > 0 }
                "altars=${slots.sumOf { altarCount(inventory.getItem(it)) }} slots=$slots"
            },
        )
        println("ColorProgress new world altar evidence: client $client")
        if (!client.startsWith("altars=1 slots=[")) failures += "new world handout on the client: $client"
    }

    private fun setAltarInHand(context: ClientGameTestContext, world: TestSingleplayerContext, present: Boolean) {
        world.server.runOnServer(
            FailableConsumer {
                val player = world.connection.serverPlayer
                player.inventory.clearContent()
                if (present) player.inventory.setItem(0, ItemStack(ModBlocks.ALTAR_ITEM, 1))
                player.inventory.setSelectedSlot(0)
                player.inventoryMenu.broadcastChanges()
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        context.waitTicks(10)
    }

    private fun isMissingTexture(color: Rgb) = color.red > 180 && color.blue > 180 && color.green < 70

    // The red of the altar's torii: a reddish pixel that neither the missing model (magenta and black) nor a black icon has.
    private fun isToriiRed(color: Rgb) = color.red >= 50 && color.red - color.green >= 25 && color.red - color.blue >= 25

    private fun slotRect(context: ClientGameTestContext, slotIndex: Int): IntArray = context.computeOnClient(
        FailableFunction { client ->
            val screen = client.gui.screen() as InventoryScreen
            var owner: Class<*> = screen.javaClass
            while (owner != AbstractContainerScreen::class.java) owner = owner.superclass
            val left = owner.getDeclaredField("leftPos").apply { isAccessible = true }.getInt(screen)
            val top = owner.getDeclaredField("topPos").apply { isAccessible = true }.getInt(screen)
            val slot = screen.menu.getSlot(slotIndex)
            intArrayOf(left + slot.x, top + slot.y)
        },
    )

    private fun altarIsDrawn(context: ClientGameTestContext, world: TestSingleplayerContext, shadersOn: Boolean) {
        val label = if (shadersOn) "shaders-on" else "shaders-off"
        setShaderState(context, 0xFFFF, enableShaders = shadersOn)
        setAltarInHand(context, world, present = true)
        val with = readScreenshot(takeScreenshot(context, "starter-altar-$label-held"))

        // The inventory screen with the altar in the first hotbar slot (menu slot 36), then the same screen without it.
        context.setScreen { InventoryScreen(checkNotNull(Minecraft.getInstance().player)) }
        context.waitForScreen(InventoryScreen::class.java)
        context.waitTicks(5)
        val (slotX, slotY) = slotRect(context, HOTBAR_SLOT_0_MENU_INDEX)
        val inventoryWith = readScreenshot(takeScreenshot(context, "starter-altar-$label-inventory"))
        setAltarInHand(context, world, present = false)
        val inventoryWithout = readScreenshot(takeScreenshot(context, "starter-altar-$label-inventory-empty"))
        context.setScreen { null }
        context.waitForScreen(null)
        context.waitTicks(5)
        val without = readScreenshot(takeScreenshot(context, "starter-altar-$label-empty"))

        val iconLeft = with.width / 2 - 91 + 3
        val iconTop = with.height - 19
        val icon = changedPixels(with, without, iconLeft until iconLeft + 16, iconTop until iconTop + 16)
        val hand = changedPixels(with, without, with.width / 2 until with.width, with.height / 2 until with.height)
        val slot = changedPixels(inventoryWith, inventoryWithout, slotX until slotX + 16, slotY until slotY + 16)
        val evidence = "$label hotbar icon changed=${icon.changed}/256 missingColor=${icon.missing} toriiRed=${icon.torii} " +
            "sample=${icon.sample}; hand changed=${hand.changed} missingColor=${hand.missing} toriiRed=${hand.torii} " +
            "sample=${hand.sample}; inventory slot at ($slotX,$slotY) changed=${slot.changed}/256 missingColor=${slot.missing} " +
            "toriiRed=${slot.torii} sample=${slot.sample} (window ${with.width}x${with.height})"
        println("ColorProgress starter altar pixel evidence: $evidence")
        val drawn = icon.changed >= 50 && icon.missing == 0 && icon.torii >= MIN_TORII_ICON_PIXELS &&
            hand.changed >= 2000 && hand.missing == 0 && hand.torii >= MIN_TORII_HAND_PIXELS &&
            slot.changed >= 50 && slot.missing == 0 && slot.torii >= MIN_TORII_ICON_PIXELS
        if (!drawn) failures += "altar item pixels: $evidence"
    }

    private class Pixels(val changed: Int, val missing: Int, val torii: Int, val sample: String)

    private fun changedPixels(with: BufferedImage, without: BufferedImage, xs: IntRange, ys: IntRange): Pixels {
        var changed = 0
        var missing = 0
        var torii = 0
        val colors = mutableMapOf<Rgb, Int>()
        for (y in ys) {
            for (x in xs) {
                val a = Rgb.fromArgb(with.getRGB(x, y))
                if (a.maxChannelDifference(Rgb.fromArgb(without.getRGB(x, y))) > 12) {
                    changed++
                    colors.merge(a, 1, Int::plus)
                    if (isToriiRed(a)) torii++
                }
                if (isMissingTexture(a)) missing++
            }
        }
        val dominant = colors.maxByOrNull { it.value }
        return Pixels(changed, missing, torii, dominant?.let { "dominant ${it.key} x${it.value}" } ?: "none")
    }
}
