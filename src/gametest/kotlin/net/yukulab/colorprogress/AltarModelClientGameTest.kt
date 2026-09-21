package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.Color
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

class AltarModelClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { singleplayer ->
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    for (x in -4..4) {
                        for (z in -4..4) {
                            level.setBlockAndUpdate(BlockPos(x, 64, z), Blocks.CONCRETE.white().defaultBlockState())
                        }
                    }
                    level.setBlockAndUpdate(BlockPos(0, 65, 0), ModBlocks.ALTAR.defaultBlockState())
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            context.waitTicks(5)
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val player = singleplayer.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(server.overworld(), 0.5, 67.0, -5.0, emptySet(), 0.0F, 0.0F, false)
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.bobView().set(false)
                    client.options.fov().set(50)
                    client.options.renderDistance().set(4)
                },
            )
            context.input.lookAt(BlockPos(0, 66, 0))
            singleplayer.connection.waitForChunksRender()
            if (FabricLoader.getInstance().isModLoaded("iris")) {
                setShaderState(context, 65535)
            } else {
                net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask(context, 65535)
            }
            singleplayer.connection.waitForChunksRender()

            val screenshot = takeScreenshot(context, "altar-model-test")
            val image = ImageIO.read(screenshot.toFile())
            val texture = loadTexture()
            val textureBand = redHueBand(texture)
            val redPixels = renderedRedPixels(image, textureBand)
            val highestRed = redPixels.minOfOrNull { it.second }
            val bottomRed = redPixels.maxOfOrNull { it.second }
            val modelTop = highestRed ?: throw AssertionError("Altar render has no red pixels")
            println(
                "ColorProgress altar model evidence: texture=${texture.width}x${texture.height}, " +
                    "textureRedHue=${textureBand.first}-${textureBand.second}, renderedRed=${redPixels.size}, " +
                    "renderedY=$highestRed-$bottomRed, RGB=${redPixels.take(8).map { it.first }}",
            )
            check(redPixels.size >= MIN_RED_PIXELS) {
                "Altar render has no red torii pixels from altar.png: count=${redPixels.size}, " +
                    "hueBand=$textureBand"
            }
            check(modelTop < image.height * MODEL_TOP_MAX_RATIO) {
                "Altar model did not render taller than one block: highestRedY=$highestRed, image=${image.width}x${image.height}"
            }
            check(bottomRed != null && bottomRed - modelTop >= MIN_MODEL_PIXEL_HEIGHT) {
                "Altar render is too short for the fox+torii model: yRange=$highestRed-$bottomRed"
            }
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun loadTexture(): BufferedImage {
        val path = FabricLoader.getInstance().getModContainer("colorprogress").orElseThrow()
            .findPath("assets/colorprogress/textures/block/altar.png").orElseThrow()
        return ImageIO.read(path.toFile()) ?: throw AssertionError("Unable to decode altar texture: $path")
    }

    private fun redHueBand(image: BufferedImage): Pair<Float, Float> {
        val hues = buildList {
            for (y in 0 until image.height) {
                for (x in 0 until image.width) {
                    val rgb = Rgb.fromArgb(image.getRGB(x, y))
                    if (rgb.red > rgb.green + RED_CHANNEL_GAP && rgb.red > rgb.blue + RED_CHANNEL_GAP) {
                        add(Color.RGBtoHSB(rgb.red, rgb.green, rgb.blue, null)[0])
                    }
                }
            }
        }
        check(hues.isNotEmpty()) { "altar.png has no red cluster" }
        return hues.min() to hues.max()
    }

    private fun renderedRedPixels(image: BufferedImage, hueBand: Pair<Float, Float>): List<Pair<Rgb, Int>> = buildList {
        for (y in image.height / 8 until image.height * 3 / 4) {
            for (x in image.width / 4 until image.width * 3 / 4) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                val hue = Color.RGBtoHSB(rgb.red, rgb.green, rgb.blue, null)[0]
                if (rgb.red > rgb.green + RED_CHANNEL_GAP && rgb.red > rgb.blue + RED_CHANNEL_GAP &&
                    hueMatches(hue, hueBand)
                ) {
                    add(rgb to y)
                }
            }
        }
    }

    private fun hueMatches(hue: Float, hueBand: Pair<Float, Float>): Boolean {
        val lower = hueBand.first - HUE_TOLERANCE
        val upper = hueBand.second + HUE_TOLERANCE
        return hue in lower..upper || hue - 1.0F in lower..upper || hue + 1.0F in lower..upper
    }

    companion object {
        private const val RED_CHANNEL_GAP = 8
        private const val HUE_TOLERANCE = 0.08F
        private const val MIN_RED_PIXELS = 8
        private const val MODEL_TOP_MAX_RATIO = 0.58
        private const val MIN_MODEL_PIXEL_HEIGHT = 40
    }
}
