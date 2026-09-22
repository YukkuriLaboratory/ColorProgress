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
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

class TranslucentColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { world ->
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(50)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            for (scene in listOf("red-water", "blue-water", "white-glass", "blue-glass", "sky-water", "sky-glass")) {
                world.server.runOnServer(
                    FailableConsumer { server ->
                        val level = server.overworld()
                        val player = world.connection.serverPlayer
                        player.setGameMode(GameType.SPECTATOR)
                        player.teleportTo(level, 0.5, 125.0, -4.5, emptySet(), 0.0F, 0.0F, false)
                        for (x in -12..12) {
                            for (y in 115..140) {
                                for (z in -12..12) {
                                    level.setBlock(BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2)
                                }
                            }
                        }
                        for (x in -5..5) {
                            for (y in 120..135) {
                                for (z in 0..5) {
                                    val block = when {
                                        z == 2 && scene == "red-water" -> Blocks.WOOL.red()
                                        z == 2 && scene == "blue-water" -> Blocks.WOOL.blue()
                                        x == -5 || x == 5 || y == 120 || y == 135 || z == 5 || z == 0 || z == 2 -> Blocks.BARRIER
                                        z == 3 && scene == "red-water" -> Blocks.WOOL.red()
                                        z == 3 && (scene == "blue-water" || scene == "blue-glass") -> Blocks.WOOL.blue()
                                        z == 3 && scene == "white-glass" -> Blocks.WOOL.white()
                                        z == 1 && scene.endsWith("water") -> Blocks.WATER
                                        z == 1 && scene.endsWith("glass") -> Blocks.STAINED_GLASS.red()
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
                context.input.lookAt(BlockPos(0, 127, 3))
                world.connection.waitForChunksRender()
                setIrisShadersEnabled(context, false)
                world.connection.waitForChunksRender(false)
                val baseline = readScreenshot(takeScreenshot(context, "translucent-$scene-baseline"))
                setShaderState(context, 0)
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 125, 1))
                val locked = readScreenshot(takeScreenshot(context, "translucent-$scene-locked"))
                val dye = when (scene) {
                    "blue-water" -> DyeColor.BLUE
                    "sky-water" -> DyeColor.BLUE
                    else -> DyeColor.RED
                }
                applyMask(context, 1 shl dye.ordinal)
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 125, 1))
                val unlocked = readScreenshot(takeScreenshot(context, "translucent-$scene-unlocked"))
                checkRegion(scene, baseline, locked, unlocked, failures)
            }
            applyMask(context, 0)
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    private fun checkRegion(
        scene: String,
        baseline: BufferedImage,
        locked: BufferedImage,
        unlocked: BufferedImage,
        failures: MutableList<String>,
    ) {
        var samples = 0
        var gray = 0
        var restored = 0
        val center = baseline.width / 2 to baseline.height / 2
        for (x in center.first - 32..center.first + 32 step 4) {
            for (y in center.second - 32..center.second + 32 step 4) {
                val off = Rgb.fromArgb(baseline.getRGB(x, y))
                val before = Rgb.fromArgb(locked.getRGB(x, y))
                val after = Rgb.fromArgb(unlocked.getRGB(x, y))
                if (off.channelSpread < 20) continue
                samples++
                if (before.channelSpread <= 2) gray++
                val dominant = if (scene == "blue-water" || scene == "sky-water") {
                    after.blue - maxOf(after.red, after.green)
                } else {
                    after.red - maxOf(after.green, after.blue)
                }
                // Water's high opacity attenuates the wool's chroma even with correct classification.
                if (dominant >= if (scene == "red-water") 10 else 20) restored++
            }
        }
        fun rgb(image: BufferedImage) = Rgb.fromArgb(image.getRGB(center.first + 16, center.second + 16))
        val evidence = "$scene samples=$samples gray=$gray restored=$restored at=${center.first + 16},${center.second + 16}" +
            " baseline=${rgb(baseline)} locked=${rgb(locked)} unlocked=${rgb(unlocked)}"
        println("ColorProgress translucent evidence: $evidence")
        if (samples < 100 || gray < samples * 9 / 10 || restored < samples * 9 / 10) {
            failures += "Translucent hue must survive only its unlock before blending: $evidence"
        }
    }
}
