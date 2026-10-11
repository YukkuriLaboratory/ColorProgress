package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

/**
 * GH#44: unlocked colors must survive dark scenes (night, caves). The sheep hits the
 * HSV fallback path (entities carry no explicit color ID), so once the lightmap kept
 * the sampled value under MIN_VALUE the shader used to grayscale the coat entirely.
 */
class GrayscaleDarknessClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { singleplayer ->
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    singleplayer.connection.serverPlayer.setGameMode(GameType.SPECTATOR)

                    for (x in -10..10) {
                        for (y in 58..76) {
                            for (z in -14..12) {
                                level.setBlockAndUpdate(BlockPos(x, y, z), Blocks.AIR.defaultBlockState())
                            }
                        }
                    }
                    // Sealed room: no block light and no sky light, so the lightmap stays at
                    // its darkest value for the whole test regardless of the time of day.
                    for (x in -8..8) {
                        for (z in -12..10) {
                            level.setBlockAndUpdate(BlockPos(x, 64, z), Blocks.CONCRETE.white().defaultBlockState())
                        }
                    }
                    for (x in -8..8) {
                        for (y in 65..75) {
                            for (z in -12..10) {
                                val boundary = x == -8 || x == 8 || z == -12 || z == 10 || y == 75
                                level.setBlockAndUpdate(
                                    BlockPos(x, y, z),
                                    if (boundary) Blocks.STONE.defaultBlockState() else Blocks.AIR.defaultBlockState(),
                                )
                            }
                        }
                    }

                    val sheep = checkNotNull(EntityTypes.SHEEP.create(level, EntitySpawnReason.COMMAND))
                    sheep.setColor(DyeColor.RED)
                    sheep.setNoAi(true)
                    sheep.setPersistenceRequired()
                    sheep.snapTo(0.5, 65.0, 0.5, 180.0F, 0.0F)
                    check(level.addFreshEntity(sheep)) { "Failed to add the red sheep to the darkness game-test world" }
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()

            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(35)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    singleplayer.connection.serverPlayer.teleportTo(
                        server.overworld(),
                        0.5,
                        66.5,
                        -9.5,
                        emptySet(),
                        0.0F,
                        0.0F,
                        false,
                    )
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 65, 0))
            singleplayer.connection.waitForChunksRender()

            // Shader-off reference: pick sheep coat pixels by their vanilla red dominance
            // in the dark scene, then reuse the identical coordinates for both masks.
            setIrisShadersEnabled(context, false)
            singleplayer.connection.waitForChunksRender(false)
            val offImage = readScreenshot(takeScreenshot(context, "dark-off"))
            val samples = selectCoatSamples(offImage)
            check(samples.size >= MIN_COAT_SAMPLES) {
                "Darkness fixture missing sheep coat pixels: ${samples.size}, examples=${samples.take(8)}"
            }
            println("ColorProgress darkness coat pixels: samples=${samples.size}, examples=${samples.take(12)}")

            setShaderState(context, 1 shl DyeColor.RED.ordinal)
            singleplayer.connection.waitForChunksRender(false)
            val unlocked = readScreenshot(takeScreenshot(context, "dark-red-unlocked"))
            assertUnlockedColorSurvives(samples, unlocked)

            applyMask(context, 0)
            singleplayer.connection.waitForChunksRender(false)
            val locked = readScreenshot(takeScreenshot(context, "dark-all-locked"))
            assertLockedStaysGrayscale(samples, locked)
        }

        context.waitForScreen(TitleScreen::class.java)
    }

    private fun selectCoatSamples(offImage: BufferedImage): List<Pair<Int, Int>> {
        val samples = mutableListOf<Pair<Int, Int>>()
        for (y in (offImage.height * 3 / 10)..(offImage.height * 7 / 10) step 2) {
            for (x in (offImage.width * 2 / 5)..(offImage.width * 3 / 5) step 2) {
                val pixel = Rgb.fromArgb(offImage.getRGB(x, y))
                if (pixel.red - maxOf(pixel.green, pixel.blue) >= OFF_RED_DOMINANCE && pixel.red >= OFF_RED_MIN) {
                    samples += x to y
                }
            }
        }
        return samples
    }

    private fun assertUnlockedColorSurvives(samples: List<Pair<Int, Int>>, unlocked: BufferedImage) {
        val retained = mutableListOf<Rgb>()
        val failed = mutableListOf<Triple<Int, Int, Rgb>>()
        for ((x, y) in samples) {
            val pixel = Rgb.fromArgb(unlocked.getRGB(x, y))
            if (pixel.red >= DARK_MIN_RED && pixel.red - pixel.green >= DARK_RED_MARGIN &&
                pixel.red - pixel.blue >= DARK_RED_MARGIN
            ) {
                retained += pixel
            } else {
                failed += Triple(x, y, pixel)
            }
        }
        println(
            "ColorProgress darkness unlocked evidence: retained=${retained.size}/${samples.size}, " +
                "representative=${retained.take(12)}, failures=${failed.take(12)}",
        )
        check(retained.size >= samples.size * PASS_RATIO) {
            "GH#44 regression: unlocked red lost its hue in the dark. " +
                "retained=${retained.size}/${samples.size}, failures=${failed.take(12)}"
        }
    }

    private fun assertLockedStaysGrayscale(samples: List<Pair<Int, Int>>, locked: BufferedImage) {
        val grayscale = mutableListOf<Rgb>()
        val leaked = mutableListOf<Triple<Int, Int, Rgb>>()
        for ((x, y) in samples) {
            val pixel = Rgb.fromArgb(locked.getRGB(x, y))
            if (pixel.channelSpread <= DARK_GRAYSCALE_TOLERANCE) {
                grayscale += pixel
            } else {
                leaked += Triple(x, y, pixel)
            }
        }
        println(
            "ColorProgress darkness locked evidence: grayscale=${grayscale.size}/${samples.size}, " +
                "representative=${grayscale.take(12)}, leaks=${leaked.take(12)}",
        )
        check(grayscale.size >= samples.size * PASS_RATIO) {
            "Locked coat pixels gained color in the dark (mask=0). " +
                "grayscale=${grayscale.size}/${samples.size}, leaks=${leaked.take(12)}"
        }
    }

    private companion object {
        const val MIN_COAT_SAMPLES = 30
        const val PASS_RATIO = 0.75
        const val OFF_RED_DOMINANCE = 4
        const val OFF_RED_MIN = 8
        const val DARK_MIN_RED = 4

        // Post-lightmap values in the dark are tiny; quantization noise is around ±1 per channel.
        const val DARK_RED_MARGIN = 2
        const val DARK_GRAYSCALE_TOLERANCE = 5
    }
}
