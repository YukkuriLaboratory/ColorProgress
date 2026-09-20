package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.BlockPos
import net.minecraft.util.RandomSource
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

class ToriiPortalParticleClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val artifactPrefix = "torii-particles-${System.currentTimeMillis()}"
        val portalPos = BlockPos(0, 125, 0)
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    for (x in -5..5) {
                        for (z in -5..5) {
                            level.setBlockAndUpdate(BlockPos(x, 124, z), Blocks.STONE.defaultBlockState())
                            for (y in 125..130) {
                                val block = if (z == 3) Blocks.CONCRETE.white() else Blocks.AIR
                                level.setBlockAndUpdate(BlockPos(x, y, z), block.defaultBlockState())
                            }
                        }
                    }
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, 0.5, 124.5, -3.5, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(50)
                    client.options.bobView().set(false)
                },
            )
            context.input.lookAt(portalPos)
            world.connection.waitForChunksRender()
            applyMask(context, 65535)
            setIrisShadersEnabled(context, false)
            try {
                context.waitTicks(60)
                val control = purplePixels(readScreenshot(takeScreenshot(context, "$artifactPrefix-control")))
                println("Torii particle control: purple=${control.size}, RGB=${control.take(5)}")
                check(control.size <= 2) { "Negative control contains purple pixels: ${control.size}" }
                world.server.runOnServer(
                    FailableConsumer { server ->
                        server.overworld().setBlockAndUpdate(portalPos, ModBlocks.TORII_PORTAL.defaultBlockState())
                    },
                )
                context.waitTick()
                world.connection.waitForClientboundPackets()
                world.connection.waitForChunksRender()
                val counts = (1..3).map { sample ->
                    val random = RandomSource.create(12345L + sample)
                    // Drive the real block callback once per tick, avoiding random ambient block selection.
                    // Particle creation, aging and rendering still go through the actual client engine.
                    repeat(60) {
                        context.runOnClient(
                            FailableConsumer { client ->
                                val level = checkNotNull(client.level)
                                val state = level.getBlockState(portalPos)
                                check(state.`is`(ModBlocks.TORII_PORTAL))
                                state.block.animateTick(state, level, portalPos, random)
                            },
                        )
                        context.waitTick()
                    }
                    val path = takeScreenshot(context, "$artifactPrefix-portal-$sample")
                    val pixels = purplePixels(readScreenshot(path))
                    println(
                        "Torii particle sample=$sample: purple=${pixels.size}, control=${control.size}, " +
                            "RGB=${pixels.take(5)}, PNG=$path",
                    )
                    pixels.size
                }
                check(counts.all { it - control.size >= 24 }) {
                    "Torii PORTAL particles missing: purple=$counts, control=${control.size}, required delta >= 24"
                }
            } finally {
                setIrisShadersEnabled(context, true)
                applyMask(context, 0)
            }
        }
    }

    private fun purplePixels(image: BufferedImage): List<String> = buildList {
        for (y in image.height / 5 until image.height * 4 / 5) {
            for (x in image.width / 4 until image.width * 3 / 4) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                if (rgb.blue > 150 && rgb.red > 80 && rgb.green < 130) add("($x,$y):$rgb")
            }
        }
    }
}
