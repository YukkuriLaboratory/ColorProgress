package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs

class GrayscaleShaderClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        check(FabricLoader.getInstance().isModLoaded("iris")) { "Iris is not loaded in the client game test runtime" }
        check(FabricLoader.getInstance().isModLoaded("sodium")) { "Sodium is not loaded in the client game test runtime" }

        context.worldBuilder().create().use { singleplayer ->
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val player = singleplayer.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, 0.5, 65.0, -3.5, emptySet(), 0.0F, 0.0F, false)

                    for (x in -10..10) {
                        for (y in 60..75) {
                            for (z in -10..10) {
                                level.setBlockAndUpdate(BlockPos(x, y, z), Blocks.AIR.defaultBlockState())
                            }
                        }
                    }
                    for (x in -10..10) {
                        for (z in -10..10) {
                            level.setBlockAndUpdate(BlockPos(x, 64, z), Blocks.CONCRETE.white().defaultBlockState())
                        }
                    }

                    for (x in -2..2) {
                        for (y in 64..68) {
                            level.setBlockAndUpdate(BlockPos(x, y, 2), Blocks.CONCRETE.white().defaultBlockState())
                        }
                    }

                    val sheep = checkNotNull(EntityTypes.SHEEP.create(level, EntitySpawnReason.COMMAND))
                    sheep.setColor(DyeColor.RED)
                    sheep.setNoAi(true)
                    sheep.setPersistenceRequired()
                    sheep.snapTo(0.5, 65.0, 0.5, 180.0F, 0.0F)
                    check(level.addFreshEntity(sheep)) { "Failed to add the red sheep to the client game-test world" }
                    buildColoredRoom { pos, block -> level.setBlockAndUpdate(pos, block.defaultBlockState()) }
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()

            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(50)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            context.input.lookAt(BlockPos(0, 66, 1))
            singleplayer.connection.waitForChunksRender()

            setIrisShadersEnabled(context, false)
            singleplayer.connection.waitForChunksRender(false)
            val sanityScreenshot = takeScreenshot(context, "world-render-sanity")
            val sanityImage = readScreenshot(sanityScreenshot)
            val sanityEvidence = assertWorldGeometryVisible(sanityImage)
            println("ColorProgress world-render sanity evidence: $sanityEvidence")

            setIrisShadersEnabled(context, true)
            applyMask(context, 0)
            singleplayer.connection.waitForChunksRender(false)
            val lockedScreenshot = takeScreenshot(context, "shader-all-locked")

            applyMask(context, 1 shl DyeColor.RED.ordinal)
            singleplayer.connection.waitForChunksRender(false)
            val redUnlockedScreenshot = takeScreenshot(context, "shader-red-unlocked")

            val lockedImage = readScreenshot(lockedScreenshot)
            val unlockedImage = readScreenshot(redUnlockedScreenshot)
            val evidence = assertShaderEvidence(lockedImage, unlockedImage)
            println("ColorProgress shader screenshot evidence: $evidence")
            val entityEvidence = assertEntityShaderEvidence(lockedImage, unlockedImage)
            println("ColorProgress entity shader screenshot evidence: $entityEvidence")
        }

        context.waitForScreen(TitleScreen::class.java)
    }

    private fun applyMask(context: ClientGameTestContext, mask: Int) {
        context.runOnClient(
            FailableConsumer {
                ClientUnlockState.update(mask, List(16) { 0 }, List(16) { 16 })
                ClientUnlockState.notify(mask)
            },
        )
        context.waitTicks(SHADER_RELOAD_TICKS)
    }

    private fun setIrisShadersEnabled(context: ClientGameTestContext, enabled: Boolean) {
        context.runOnClient(
            FailableConsumer {
                val apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi")
                val api = apiClass.getMethod("getInstance").invoke(null)
                val config = apiClass.getMethod("getConfig").invoke(api)
                val configClass = Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig")
                configClass.getMethod("setShadersEnabledAndApply", java.lang.Boolean.TYPE).invoke(config, enabled)
            },
        )
        context.waitTicks(SHADER_RELOAD_TICKS)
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

    private fun assertWorldGeometryVisible(image: BufferedImage): String {
        val redPixels = mutableListOf<PixelSample>()
        val greenPixels = mutableListOf<PixelSample>()
        for (y in image.height / 5 until image.height * 4 / 5 step SAMPLE_STEP) {
            for (x in image.width / 10 until image.width * 9 / 10 step SAMPLE_STEP) {
                val pixel = Rgb.fromArgb(image.getRGB(x, y))
                if (pixel.red - maxOf(pixel.green, pixel.blue) >= WORLD_COLOR_DOMINANCE) {
                    redPixels += PixelSample(x, y, pixel)
                }
                if (pixel.green - maxOf(pixel.red, pixel.blue) >= WORLD_COLOR_DOMINANCE) {
                    greenPixels += PixelSample(x, y, pixel)
                }
            }
        }
        check(redPixels.size >= REQUIRED_WORLD_PIXELS && greenPixels.size >= REQUIRED_WORLD_PIXELS) {
            "World-render sanity did not find both wool colors: red=${redPixels.size}, green=${greenPixels.size}, " +
                "redExamples=${redPixels.take(6)}, greenExamples=${greenPixels.take(6)}"
        }
        return "red pixels=${redPixels.size}, green pixels=${greenPixels.size}, " +
            "redExamples=${redPixels.take(6)}, greenExamples=${greenPixels.take(6)}"
    }

    private fun assertShaderEvidence(locked: BufferedImage, unlocked: BufferedImage): String {
        check(locked.width == unlocked.width && locked.height == unlocked.height) {
            "Screenshot dimensions differ: ${locked.width}x${locked.height} and ${unlocked.width}x${unlocked.height}"
        }

        val evidence = mutableListOf<PixelEvidence>()
        for (y in locked.height / 5 until locked.height * 4 / 5 step SAMPLE_STEP) {
            for (x in locked.width / 10 until locked.width * 9 / 10 step SAMPLE_STEP) {
                val before = Rgb.fromArgb(locked.getRGB(x, y))
                val after = Rgb.fromArgb(unlocked.getRGB(x, y))
                if (
                    before.channelSpread <= GRAYSCALE_TOLERANCE &&
                    after.red - maxOf(after.green, after.blue) >= RED_DOMINANCE &&
                    after.red - before.red >= RED_GAIN
                ) {
                    evidence += PixelEvidence(x, y, before, after)
                }
            }
        }
        check(evidence.size >= REQUIRED_EVIDENCE_PIXELS) {
            "Did not find enough grayscale-to-red pixels: ${evidence.size}, first=${evidence.take(12)}"
        }
        return "matching pixels=${evidence.size}, examples=${evidence.take(12)}"
    }

    private fun assertEntityShaderEvidence(locked: BufferedImage, unlocked: BufferedImage): String {
        val evidence = mutableListOf<PixelEvidence>()
        for (y in locked.height * 2 / 5 until locked.height * 4 / 5 step ENTITY_SAMPLE_STEP) {
            for (x in locked.width * 2 / 5 until locked.width * 3 / 5 step ENTITY_SAMPLE_STEP) {
                val before = Rgb.fromArgb(locked.getRGB(x, y))
                val after = Rgb.fromArgb(unlocked.getRGB(x, y))
                if (
                    before.channelSpread <= GRAYSCALE_TOLERANCE &&
                    after.red - maxOf(after.green, after.blue) >= RED_DOMINANCE &&
                    after.red - before.red >= RED_GAIN
                ) {
                    evidence += PixelEvidence(x, y, before, after)
                }
            }
        }
        check(evidence.size >= REQUIRED_ENTITY_EVIDENCE_PIXELS) {
            "Did not find enough red-sheep grayscale-to-red pixels: ${evidence.size}, first=${evidence.take(12)}"
        }
        return "matching pixels=${evidence.size}, examples=${evidence.take(12)}"
    }

    private fun buildColoredRoom(setBlock: (BlockPos, net.minecraft.world.level.block.Block) -> Unit) {
        for (y in 64..72) {
            for (x in -6..6) {
                val block = if (x <= 0) Blocks.WOOL.red() else Blocks.WOOL.green()
                setBlock(BlockPos(x, y, 3), block)
                setBlock(BlockPos(x, y, -8), block)
            }
            for (z in -8..3) {
                val block = if (z <= -3) Blocks.WOOL.red() else Blocks.WOOL.green()
                setBlock(BlockPos(-6, y, z), block)
                setBlock(BlockPos(6, y, z), block)
            }
        }
    }

    private data class PixelEvidence(val x: Int, val y: Int, val before: Rgb, val after: Rgb)

    private data class PixelSample(val x: Int, val y: Int, val color: Rgb)

    private data class Rgb(val red: Int, val green: Int, val blue: Int) {
        val channelSpread: Int = maxOf(abs(red - green), abs(red - blue), abs(green - blue))

        companion object {
            fun fromArgb(argb: Int): Rgb = Rgb(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)
        }
    }

    private companion object {
        const val SHADER_RELOAD_TICKS = 80
        const val MIN_SCREENSHOT_BYTES = 10_000L
        const val GRAYSCALE_TOLERANCE = 12
        const val RED_DOMINANCE = 25
        const val RED_GAIN = 20
        const val WORLD_COLOR_DOMINANCE = 10
        const val SAMPLE_STEP = 8
        const val ENTITY_SAMPLE_STEP = 2
        const val REQUIRED_WORLD_PIXELS = 24
        const val REQUIRED_EVIDENCE_PIXELS = 12
        const val REQUIRED_ENTITY_EVIDENCE_PIXELS = 24
    }
}
