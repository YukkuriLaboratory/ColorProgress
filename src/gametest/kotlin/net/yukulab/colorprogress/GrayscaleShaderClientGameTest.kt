package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.commands.arguments.EntityAnchorArgument
import net.minecraft.core.BlockPos
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs

class GrayscaleShaderClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (System.getProperty(SHADER_TEST_PROPERTY) != SHADER_TEST_REQUIRED_VALUE) {
            println(
                "SKIPPED GrayscaleShaderClientGameTest: real GPU verification is required; " +
                    "rerun with -D$SHADER_TEST_PROPERTY=$SHADER_TEST_REQUIRED_VALUE",
            )
            return
        }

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

                    for (x in -3..0) {
                        for (y in 64..68) {
                            level.setBlockAndUpdate(BlockPos(x, y, 1), Blocks.WOOL.red().defaultBlockState())
                        }
                    }
                    for (x in 1..4) {
                        for (y in 64..68) {
                            level.setBlockAndUpdate(BlockPos(x, y, 1), Blocks.WOOL.green().defaultBlockState())
                        }
                    }
                    buildColoredRoom { pos, block -> level.setBlockAndUpdate(pos, block.defaultBlockState()) }
                },
            )
            singleplayer.connection.waitForClientboundPackets()
            singleplayer.connection.waitForChunksRender()

            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(50)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                    client.player?.apply {
                        snapTo(0.5, 65.0, -3.5, 0.0F, 0.0F)
                        lookAt(EntityAnchorArgument.Anchor.EYES, Vec3(0.5, 66.0, 1.5))
                    }
                },
            )
            singleplayer.connection.waitForChunksRender()
            context.waitTicks(100)

            applyMask(context, 0)
            val lockedScreenshot = takeScreenshot(context, "shader-all-locked")

            applyMask(context, 1 shl DyeColor.RED.ordinal)
            val redUnlockedScreenshot = takeScreenshot(context, "shader-red-unlocked")

            val lockedImage = ImageIO.read(lockedScreenshot.toFile())
                ?: throw AssertionError("Unable to decode screenshot: $lockedScreenshot")
            val unlockedImage = ImageIO.read(redUnlockedScreenshot.toFile())
                ?: throw AssertionError("Unable to decode screenshot: $redUnlockedScreenshot")
            val evidence = assertShaderEvidence(lockedImage, unlockedImage)
            println("ColorProgress shader screenshot evidence: $evidence")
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

    private data class Rgb(val red: Int, val green: Int, val blue: Int) {
        val channelSpread: Int = maxOf(abs(red - green), abs(red - blue), abs(green - blue))

        companion object {
            fun fromArgb(argb: Int): Rgb = Rgb(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)
        }
    }

    private companion object {
        const val SHADER_TEST_PROPERTY = "colorprogress.shaderTest"
        const val SHADER_TEST_REQUIRED_VALUE = "requireIrisRender"
        const val SHADER_RELOAD_TICKS = 80
        const val MIN_SCREENSHOT_BYTES = 10_000L
        const val GRAYSCALE_TOLERANCE = 12
        const val RED_DOMINANCE = 25
        const val RED_GAIN = 20
        const val SAMPLE_STEP = 8
        const val REQUIRED_EVIDENCE_PIXELS = 12
    }
}
