package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

class LavaColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, 0.5, 125.0, -4.5, emptySet(), 0.0F, 0.0F, false)
                    for (x in -6..6) {
                        for (y in 120..135) {
                            for (z in 0..4) {
                                val block = when {
                                    x == -6 || x == 6 || y == 120 || y == 135 || z == 4 -> Blocks.CONCRETE.gray()
                                    z == 0 || z == 2 -> Blocks.BARRIER
                                    z == 1 -> Blocks.LAVA
                                    else -> Blocks.AIR
                                }
                                level.setBlock(BlockPos(x, y, z), block.defaultBlockState(), 2)
                            }
                        }
                    }
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(50)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            context.input.lookAt(BlockPos(0, 127, 1))
            world.connection.waitForChunksRender()
            try {
                setIrisShadersEnabled(context, false)
                world.connection.waitForChunksRender(false)
                val baseline = readScreenshot(takeScreenshot(context, "lava-baseline"))
                setIrisShadersEnabled(context, true)
                val images = listOf("locked" to 0, "orange" to (1 shl DyeColor.ORANGE.ordinal), "yellow" to (1 shl DyeColor.YELLOW.ordinal))
                    .associate { (name, mask) ->
                        applyMask(context, mask)
                        world.connection.waitForChunksRender(false)
                        name to readScreenshot(takeScreenshot(context, "lava-$name"))
                    }
                verify(baseline, images, failures)
            } finally {
                applyMask(context, 0)
            }
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    private fun verify(baseline: BufferedImage, images: Map<String, BufferedImage>, failures: MutableList<String>) {
        val points = buildList {
            for (y in baseline.height / 2 - 64..baseline.height / 2 + 64 step 4) {
                for (x in baseline.width / 2 - 64..baseline.width / 2 + 64 step 4) {
                    if (Rgb.fromArgb(baseline.getRGB(x, y)).channelSpread > 40) add(x to y)
                }
            }
        }
        check(points.size >= 500) { "Insufficient lava surface pixels: ${points.size}" }
        for ((name, image) in images) {
            val matches = points.count { (x, y) ->
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                if (name == "orange") {
                    rgb.red > rgb.green + 15 && rgb.green > rgb.blue + 15 && rgb.channelSpread > 60
                } else {
                    rgb.channelSpread <= 2
                }
            }
            val examples = points.filterIndexed { index, _ -> index % 137 == 0 }.take(8).map { (x, y) ->
                "($x,$y) baseline=${Rgb.fromArgb(baseline.getRGB(x, y))} actual=${Rgb.fromArgb(image.getRGB(x, y))}"
            }
            println("ColorProgress lava evidence: mask=$name matches=$matches/${points.size} RGB=$examples")
            if (matches < points.size * 0.98) failures += "Lava mask=$name matches=$matches/${points.size}; expected ORANGE ownership"
        }
    }
}
