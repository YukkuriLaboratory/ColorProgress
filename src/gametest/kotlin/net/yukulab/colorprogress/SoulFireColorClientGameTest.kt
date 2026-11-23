package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.GRAYSCALE_TOLERANCE
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

class SoulFireColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, 0.5, 126.0, -2.5, emptySet(), 0.0F, 0.0F, false)
                    for (x in -6..6) {
                        for (y in 120..135) {
                            for (z in -4..4) {
                                val shell = x == -6 || x == 6 || y == 120 || y == 135 || z == 4 || z == -4
                                val block = when {
                                    shell -> Blocks.CONCRETE.gray()
                                    y == 124 && z in 1..2 -> if (x < 0) Blocks.SOUL_SAND else Blocks.SOUL_SOIL
                                    y == 125 && z in 1..2 -> Blocks.SOUL_FIRE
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
                    client.options.fov().set(70)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            context.input.lookAt(BlockPos(0, 125, 1))
            world.connection.waitForChunksRender()
            try {
                setIrisShadersEnabled(context, false)
                world.connection.waitForChunksRender(false)
                val baseline = readScreenshot(takeScreenshot(context, "soul-fire-baseline"))
                setIrisShadersEnabled(context, true)
                val images = listOf(
                    "locked" to 0,
                    "light_blue" to (1 shl DyeColor.LIGHT_BLUE.ordinal),
                    "cyan" to (1 shl DyeColor.CYAN.ordinal),
                ).associate { (name, mask) ->
                    applyMask(context, mask)
                    world.connection.waitForChunksRender(false)
                    name to readScreenshot(takeScreenshot(context, "soul-fire-$name"))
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
        // Soul fire animates between frames, so compare per-image counts over a fixed region instead of fixed points.
        val region = buildList {
            for (y in baseline.height / 2 - 96..baseline.height / 2 + 96 step 2) {
                for (x in baseline.width / 2 - 160..baseline.width / 2 + 160 step 2) add(x to y)
            }
        }
        fun BufferedImage.flame() = region.map { (x, y) -> x to y to Rgb.fromArgb(getRGB(x, y)) }.filter { (_, rgb) -> rgb.isSoulFlame() }
        fun BufferedImage.colored() = region.count { (x, y) -> Rgb.fromArgb(getRGB(x, y)).channelSpread > GRAYSCALE_TOLERANCE }

        val baselineFlame = baseline.flame()
        println("ColorProgress soul fire evidence: baseline flame=${baselineFlame.size}/${region.size} RGB=${baselineFlame.sample()}")
        if (baselineFlame.size < 300) {
            failures += "Insufficient soul fire pixels in baseline: ${baselineFlame.size}"
            return
        }
        for ((name, image) in images) {
            val flame = image.flame()
            val colored = image.colored()
            println("ColorProgress soul fire evidence: mask=$name flame=${flame.size} colored=$colored RGB=${flame.sample()}")
            when (name) {
                "light_blue" -> if (flame.size < baselineFlame.size / 2) {
                    failures += "Soul fire mask=light_blue flame=${flame.size}/${baselineFlame.size}; expected LIGHT_BLUE ownership"
                }

                else -> if (colored > baselineFlame.size / 50) {
                    failures += "Soul fire mask=$name colored=$colored (flame=${flame.size}); expected grayscale"
                }
            }
        }
    }

    private fun Rgb.isSoulFlame() = blue > red + 30 && channelSpread > 40

    private fun List<Pair<Pair<Int, Int>, Rgb>>.sample() = filterIndexed { index, _ -> index % 97 == 0 }.take(6)
}
