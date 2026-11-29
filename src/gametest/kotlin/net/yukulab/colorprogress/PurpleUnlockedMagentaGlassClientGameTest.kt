package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Block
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

/**
 * Reproduction: with only PURPLE unlocked, a placed magenta (locked) stained glass pane must render gray while a
 * purple (unlocked) one keeps its hue. Every scene fills a wall at z=1 with one block type in front of a white wool
 * backdrop, so the glass tint is the only chroma in the sampled region.
 */
class PurpleUnlockedMagentaGlassClientGameTest : FabricClientGameTest {
    private data class Scene(val name: String, val block: Block, val expectGray: Boolean)

    private val scenes = listOf(
        Scene("magenta-pane", Blocks.STAINED_GLASS_PANE.pick(DyeColor.MAGENTA), true),
        Scene("magenta-glass", Blocks.STAINED_GLASS.pick(DyeColor.MAGENTA), true),
        Scene("purple-pane", Blocks.STAINED_GLASS_PANE.pick(DyeColor.PURPLE), false),
        Scene("purple-glass", Blocks.STAINED_GLASS.pick(DyeColor.PURPLE), false),
    )

    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        val purpleOnly = 1 shl DyeColor.PURPLE.ordinal
        context.worldBuilder().create().use { world ->
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(50)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )

            fun buildScene(scene: Scene) {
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
                                        z == 2 -> Blocks.BARRIER
                                        x == -5 || x == 5 || y == 120 || y == 135 || z == 5 || z == 0 -> Blocks.BARRIER
                                        z == 3 -> Blocks.WOOL.white()
                                        z == 1 -> scene.block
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
            }

            // Pass 1: shaders off (vanilla tint = baseline).
            setIrisShadersEnabled(context, false)
            val baselines = scenes.associate { scene ->
                buildScene(scene)
                world.connection.waitForChunksRender(false)
                scene.name to readScreenshot(takeScreenshot(context, "magenta-glass-${scene.name}-baseline"))
            }

            // Pass 2: shaders on, only PURPLE unlocked.
            setShaderState(context, purpleOnly)
            val purpleOnlyShots = scenes.associate { scene ->
                buildScene(scene)
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 125, 1))
                scene.name to readScreenshot(takeScreenshot(context, "magenta-glass-${scene.name}-purple-only"))
            }

            // Pass 3 (control): shaders on, everything unlocked -> the hue must be back, proving the tint is visible.
            applyMask(context, 0xFFFF)
            val allUnlockedShots = scenes.associate { scene ->
                buildScene(scene)
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 125, 1))
                scene.name to readScreenshot(takeScreenshot(context, "magenta-glass-${scene.name}-all-unlocked"))
            }
            applyMask(context, 0)

            for (scene in scenes) {
                check(
                    scene,
                    baselines.getValue(scene.name),
                    purpleOnlyShots.getValue(scene.name),
                    allUnlockedShots.getValue(scene.name),
                    failures,
                )
            }
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    private fun check(
        scene: Scene,
        baseline: BufferedImage,
        purpleOnly: BufferedImage,
        allUnlocked: BufferedImage,
        failures: MutableList<String>,
    ) {
        val cx = baseline.width / 2
        val cy = baseline.height / 2
        var samples = 0
        var grayPurpleOnly = 0
        var grayAllUnlocked = 0
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        for (x in cx - 32..cx + 32 step 4) {
            for (y in cy - 32..cy + 32 step 4) {
                val off = Rgb.fromArgb(baseline.getRGB(x, y))
                val locked = Rgb.fromArgb(purpleOnly.getRGB(x, y))
                val unlocked = Rgb.fromArgb(allUnlocked.getRGB(x, y))
                // Vanilla must be tinted here, otherwise the pixel proves nothing.
                if (off.channelSpread < MIN_BASELINE_SPREAD) continue
                samples++
                if (locked.channelSpread <= GRAY_SPREAD) grayPurpleOnly++
                if (unlocked.channelSpread <= GRAY_SPREAD) grayAllUnlocked++
                sumR += locked.red
                sumG += locked.green
                sumB += locked.blue
            }
        }
        fun rgb(image: BufferedImage) = Rgb.fromArgb(image.getRGB(cx + 16, cy + 16))
        val mean = if (samples == 0) "n/a" else Rgb((sumR / samples).toInt(), (sumG / samples).toInt(), (sumB / samples).toInt())
        val grayRate = if (samples == 0) 0.0 else grayPurpleOnly * 100.0 / samples
        val evidence = "${scene.name} expectGray=${scene.expectGray} samples=$samples " +
            "grayPurpleOnly=$grayPurpleOnly (${"%.1f".format(grayRate)}%) grayAllUnlocked=$grayAllUnlocked " +
            "meanPurpleOnly=$mean at=${cx + 16},${cy + 16} " +
            "baseline=${rgb(baseline)} purpleOnly=${rgb(purpleOnly)} allUnlocked=${rgb(allUnlocked)}"
        println("ColorProgress magenta-glass evidence: $evidence")
        if (samples < MIN_SAMPLES) {
            failures += "Too few tinted baseline samples, scene is not valid: $evidence"
            return
        }
        if (scene.expectGray && grayPurpleOnly < samples * 9 / 10) {
            failures += "Locked ${scene.name} must be gray when only purple is unlocked: $evidence"
        }
        if (!scene.expectGray && grayPurpleOnly > samples / 10) {
            failures += "Unlocked ${scene.name} must keep its hue when purple is unlocked: $evidence"
        }
        if (grayAllUnlocked > samples / 10) {
            failures += "Control: ${scene.name} must be tinted when everything is unlocked: $evidence"
        }
    }

    private companion object {
        const val MIN_BASELINE_SPREAD = 20
        const val MIN_SAMPLES = 100
        const val GRAY_SPREAD = 4
    }
}
