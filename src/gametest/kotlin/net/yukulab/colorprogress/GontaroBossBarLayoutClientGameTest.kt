package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerBossEvent
import net.minecraft.world.BossEvent
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.ClientBossAppearanceState
import net.yukulab.colorprogress.network.payload.BossAppearanceS2CPayload
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage
import java.util.UUID

/** Verifies the provided single-bar ornament and exact half-health gauge at both GUI scales. */
class GontaroBossBarLayoutClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        fun verify(label: String, assertion: () -> Unit) {
            try {
                assertion()
            } catch (failure: IllegalStateException) {
                failures += "$label: ${failure.message}"
            }
        }
        val originalScale = context.computeOnClient(FailableFunction { it.options.guiScale().get() })
        context.worldBuilder().create().use { world ->
            val decorated = ServerBossEvent(
                UUID.randomUUID(),
                Component.translatable("boss.colorprogress.gontaro"),
                BossEvent.BossBarColor.RED,
                BossEvent.BossBarOverlay.PROGRESS,
            )
            world.server.runOnServer(
                FailableConsumer {
                    world.connection.serverPlayer.setGameMode(GameType.CREATIVE)
                    decorated.progress = 0.5f
                    decorated.addPlayer(world.connection.serverPlayer)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            setShaderState(context, 65535, false)

            fun capture(name: String): Frame {
                val gui = context.computeOnClient(
                    FailableFunction { client ->
                        GuiSize(client.window.guiScaledWidth, client.window.guiScaledHeight, client.window.guiScale)
                    },
                )
                return Frame(readScreenshot(takeScreenshot(context, name)), gui)
            }

            try {
                context.runOnClient(
                    FailableConsumer {
                        ClientBossAppearanceState.update(BossAppearanceS2CPayload(decorated.id, BossPhase.CYAN.number))
                    },
                )
                for (scale in 1..2) {
                    context.runOnClient(
                        FailableConsumer { client ->
                            client.options.guiScale().set(scale)
                            client.resizeGui()
                        },
                    )
                    context.waitTicks(3)
                    val alone = capture("gontaro-layout-scale-$scale-alone")
                    verify("scale $scale actual GUI scale") {
                        check(alone.gui.scale == scale) { "Requested scale $scale but got ${alone.gui}" }
                    }
                    verify("scale $scale complete ornament") { assertDecoration(alone) }
                    verify("scale $scale exact half-health gauge") { assertHalfHealth(alone) }
                    verify("scale $scale old gauge removed") { assertOldGaugeRemoved(alone) }
                }
            } finally {
                world.server.runOnServer(
                    FailableConsumer {
                        decorated.removeAllPlayers()
                    },
                )
                world.connection.waitForClientboundPackets()
                context.runOnClient(
                    FailableConsumer { client ->
                        ClientBossAppearanceState.update(BossAppearanceS2CPayload(decorated.id, 0))
                        client.options.guiScale().set(originalScale)
                        client.resizeGui()
                    },
                )
            }
        }
        check(failures.isEmpty()) { "Gontaro boss bar layout failures:\n${failures.joinToString("\n")}" }
    }

    private fun assertHalfHealth(frame: Frame) {
        val expectedFill = Rgb.fromArgb(BossPhase.CYAN.dye.textureDiffuseColor)
        val expectedEmpty = Rgb(8, 8, 8)
        val failures = mutableListOf<String>()
        // The frame occupies texture rows 10..14, between the rope's upper and lower edges.
        // Its three interior rows of 180 pixels must fill exactly
        // the first 90 consecutive pixels in every row, leaving the following 90 empty.
        for (y in 21..23) {
            val pixels = (-90..89).map { dx -> frame.rgb(frame.cx + dx, y) }
            val kinds = pixels.map { rgb ->
                when {
                    rgb.maxChannelDifference(expectedFill) <= 8 -> 'F'
                    rgb.maxChannelDifference(expectedEmpty) <= 8 -> 'E'
                    else -> '?'
                }
            }
            val filled = kinds.count { it == 'F' }
            val empty = kinds.count { it == 'E' }
            val transitions = kinds.zipWithNext().count { (left, right) -> left != right }
            val wrong = kinds.indices.filter { index -> kinds[index] != if (index < 90) 'F' else 'E' }
            val evidence = listOf(0, 89, 90, 179).map { index -> "GUI(${frame.cx - 90 + index},$y):${pixels[index]}" }
            println(
                "Gontaro half HP scale=${frame.gui.scale} row=$y: fill=$filled, empty=$empty, " +
                    "transitions=$transitions, wrong=${wrong.size}, RGB=$evidence",
            )
            if (wrong.isNotEmpty()) failures += "row $y: expected 90 fill + 90 empty, incorrect indices=${wrong.take(10)}"
        }
        check(failures.isEmpty()) { failures.joinToString("; ") }
    }

    private fun assertOldGaugeRemoved(frame: Frame) {
        val gaugeColors = listOf(Rgb.fromArgb(BossPhase.CYAN.dye.textureDiffuseColor), Rgb(8, 8, 8), Rgb(144, 144, 144))
        val remnants = (12..16).flatMap { y ->
            val pixels = (-90..89).map { dx -> frame.rgb(frame.cx + dx, y) }
            // A half-health segment is 90 pixels wide. Reject any continuous gauge-colored
            // segment at the old position, while allowing isolated matching world pixels.
            pixels.windowed(90).mapIndexedNotNull { index, window ->
                if (window.all { rgb -> gaugeColors.any { rgb.maxChannelDifference(it) <= 8 } }) y to index else null
            }
        }
        val samples = listOf(-40, 40).map { dx -> frame.rgb(frame.cx + dx, 14) }
        println("Gontaro old gauge scale=${frame.gui.scale}: remaining segments=${remnants.size}, RGB=$samples")
        check(remnants.isEmpty()) { "The old gauge remains at screen rows 12..16: ${remnants.take(5)}" }
    }

    private fun assertDecoration(frame: Frame) {
        val upperRope = (-76..76 step 4).count { dx -> isGold(frame.rgb(frame.cx + dx, 18)) }
        val rope = (-76..76 step 4).count { dx -> isGold(frame.rgb(frame.cx + dx, 25)) }
        val knots = listOf(-112, 111).map { dx -> frame.rgb(frame.cx + dx, 20) }
        val tassels = listOf(-105..-96, 91..100).map { window ->
            window.sumOf { dx ->
                (30..48 step 2).count { y ->
                    val rgb = frame.rgb(frame.cx + dx, y)
                    rgb.red >= 150 && rgb.green >= 100 && rgb.red > rgb.blue + 40
                }
            }
        }
        val fill = frame.rgb(frame.cx - 40, 22)
        val empty = frame.rgb(frame.cx + 40, 22)
        val ropeEdges = listOf(18, 25).map { y -> frame.rgb(frame.cx - 76, y) }
        println(
            "Gontaro layout ornament: framebuffer=${frame.image.width}x${frame.image.height}, GUI=${frame.gui}, " +
                "upperRope=$upperRope, lowerRope=$rope, edgeRGB=$ropeEdges, knots=$knots, tassels=$tassels, fill=$fill, empty=$empty",
        )
        check(upperRope >= 30 && rope >= 30 && knots.all(::isGold) && tassels.all { it >= 12 }) {
            "The complete 256x39 ornament is missing or scaled incorrectly"
        }
    }

    private fun isGold(rgb: Rgb): Boolean = rgb.red >= 130 && rgb.green >= 80 && rgb.red > rgb.green + 20 && rgb.green > rgb.blue + 20

    private data class GuiSize(val width: Int, val height: Int, val scale: Int)

    private data class Frame(val image: BufferedImage, val gui: GuiSize) {
        val cx = gui.width / 2

        fun rgb(x: Int, y: Int): Rgb {
            // Use actual framebuffer/GUI dimensions, including rounding at odd window sizes.
            val px = ((x + 0.5) * image.width / gui.width).toInt()
            val py = ((y + 0.5) * image.height / gui.height).toInt()
            check(px in 0 until image.width && py in 0 until image.height) { "GUI sample ($x,$y) lies outside $gui" }
            return Rgb.fromArgb(image.getRGB(px, py))
        }
    }
}
