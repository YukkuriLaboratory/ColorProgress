package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import kotlin.math.abs

class FaceShadingClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        check(FabricLoader.getInstance().isModLoaded("iris")) { "Iris is not loaded in the client game test runtime" }
        check(FabricLoader.getInstance().isModLoaded("sodium")) { "Sodium is not loaded in the client game test runtime" }

        context.worldBuilder().create().use { singleplayer ->
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val player = singleplayer.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, CAMERA_X, CAMERA_Y, CAMERA_Z, emptySet(), 0.0F, 0.0F, false)

                    for (x in CLEAR_MIN..CLEAR_MAX) {
                        for (y in CLEAR_Y_MIN..CLEAR_Y_MAX) {
                            for (z in CLEAR_MIN..CLEAR_MAX) {
                                level.setBlockAndUpdate(BlockPos(x, y, z), Blocks.AIR.defaultBlockState())
                            }
                        }
                    }
                    for (x in FLOOR_MIN..FLOOR_MAX) {
                        for (z in FLOOR_MIN..FLOOR_MAX) {
                            level.setBlockAndUpdate(BlockPos(x, FLOOR_Y, z), Blocks.CONCRETE.white().defaultBlockState())
                        }
                    }
                    for (x in CUBE_MIN..CUBE_MAX) {
                        for (y in CUBE_Y_MIN..CUBE_Y_MAX) {
                            for (z in CUBE_MIN..CUBE_MAX) {
                                level.setBlockAndUpdate(BlockPos(x, y, z), Blocks.CONCRETE.white().defaultBlockState())
                            }
                        }
                    }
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
            context.input.lookAt(BlockPos(CUBE_LOOK_AT_X, CUBE_LOOK_AT_Y, CUBE_LOOK_AT_Z))
            singleplayer.connection.waitForChunksRender()

            setIrisShadersEnabled(context, false)
            singleplayer.connection.waitForChunksRender(false)
            waitForSceneCompiledAndVisible(context, BlockPos(CUBE_LOOK_AT_X, CUBE_LOOK_AT_Y, CUBE_LOOK_AT_Z))
            val offScreenshot = takeScreenshot(context, "shading-off")
            val offImage = readScreenshot(offScreenshot)

            setShaderState(context, 0)
            singleplayer.connection.waitForChunksRender(false)
            waitForSceneCompiledAndVisible(context, BlockPos(CUBE_LOOK_AT_X, CUBE_LOOK_AT_Y, CUBE_LOOK_AT_Z))
            val lockedScreenshot = takeScreenshot(context, "shading-locked")
            val lockedImage = readScreenshot(lockedScreenshot)

            applyMask(context, ALL_UNLOCKED_MASK)
            singleplayer.connection.waitForChunksRender(false)
            waitForSceneCompiledAndVisible(context, BlockPos(CUBE_LOOK_AT_X, CUBE_LOOK_AT_Y, CUBE_LOOK_AT_Z))
            val unlockedScreenshot = takeScreenshot(context, "shading-all-unlocked")
            val unlockedImage = readScreenshot(unlockedScreenshot)

            val offEvidence = FaceShadingEvidence.measure(offImage, "off")
            val lockedEvidence = FaceShadingEvidence.measure(lockedImage, "locked")
            val unlockedEvidence = FaceShadingEvidence.measure(unlockedImage, "all-unlocked")

            val unlockedRatio = unlockedEvidence.ratio
            println(
                "ColorProgress face-shading evidence: " +
                    "off(L_top=${offEvidence.topMedian}, L_side=${offEvidence.sideMedian}, ratio=${offEvidence.ratio}), " +
                    "locked(L_top=${lockedEvidence.topMedian}, L_side=${lockedEvidence.sideMedian}, ratio=${lockedEvidence.ratio}), " +
                    "all-unlocked(L_top=${unlockedEvidence.topMedian}, L_side=${unlockedEvidence.sideMedian}, " +
                    "ratio=$unlockedRatio), " +
                    "topSamples=${offEvidence.topSamples}, sideSamples=${offEvidence.sideSamples}, " +
                    "topRegion=${offEvidence.topRegion}, sideRegion=${offEvidence.sideRegion}",
            )

            val ratioOff = offEvidence.ratio
            val ratioLocked = lockedEvidence.ratio
            val ratioUnlocked = unlockedEvidence.ratio
            val deltaLocked = abs(ratioLocked - ratioOff)
            val deltaUnlocked = abs(ratioUnlocked - ratioOff)

            val cell = when {
                approximatelyEqual(ratioOff, ratioUnlocked) && approximatelyEqual(ratioUnlocked, ratioLocked) ->
                    "perception-only"

                !approximatelyEqual(ratioOff, ratioUnlocked) && approximatelyEqual(ratioUnlocked, ratioLocked) ->
                    "pipeline-level"

                approximatelyEqual(ratioOff, ratioUnlocked) && !approximatelyEqual(ratioUnlocked, ratioLocked) ->
                    "grayscale-math-issue"

                else -> "mixed"
            }
            println("ColorProgress face-shading interpretation: $cell")

            check(deltaLocked <= RATIO_TOLERANCE) {
                "Face shading ratio changed at mask=0: off=$ratioOff, locked=$ratioLocked, delta=$deltaLocked"
            }
            check(deltaUnlocked <= RATIO_TOLERANCE) {
                "Face shading ratio changed at mask=65535: off=$ratioOff, unlocked=$ratioUnlocked, delta=$deltaUnlocked"
            }
        }

        context.waitForScreen(TitleScreen::class.java)
    }

    private fun approximatelyEqual(a: Double, b: Double): Boolean = abs(a - b) <= RATIO_TOLERANCE

    private data class PixelRegion(val left: Int, val top: Int, val width: Int, val height: Int) {
        val right: Int = left + width
        val bottom: Int = top + height
    }

    private data class FaceShadingEvidence(
        val topMedian: Double,
        val sideMedian: Double,
        val ratio: Double,
        val topSamples: Int,
        val sideSamples: Int,
        val topRegion: PixelRegion,
        val sideRegion: PixelRegion,
    ) {
        companion object {
            fun measure(image: BufferedImage, label: String): FaceShadingEvidence {
                val topRegion = topFaceRegion(image)
                val sideRegion = sideFaceRegion(image)
                val topLuminances = sampleLuminances(image, topRegion, label, "top")
                val sideLuminances = sampleLuminances(image, sideRegion, label, "side")
                check(topLuminances.isNotEmpty()) { "No top-face samples found in $label" }
                check(sideLuminances.isNotEmpty()) { "No side-face samples found in $label" }
                val topMedian = median(topLuminances)
                val sideMedian = median(sideLuminances)
                return FaceShadingEvidence(
                    topMedian = topMedian,
                    sideMedian = sideMedian,
                    ratio = if (sideMedian > 0.0) topMedian / sideMedian else 0.0,
                    topSamples = topLuminances.size,
                    sideSamples = sideLuminances.size,
                    topRegion = topRegion,
                    sideRegion = sideRegion,
                )
            }

            private fun topFaceRegion(image: BufferedImage): PixelRegion = PixelRegion(
                left = (image.width * TOP_FACE_LEFT_RATIO).toInt(),
                top = (image.height * TOP_FACE_TOP_RATIO).toInt(),
                width = (image.width * FACE_WIDTH_RATIO).toInt(),
                height = (image.height * FACE_HEIGHT_RATIO).toInt(),
            )

            private fun sideFaceRegion(image: BufferedImage): PixelRegion = PixelRegion(
                left = (image.width * SIDE_FACE_LEFT_RATIO).toInt(),
                top = (image.height * SIDE_FACE_TOP_RATIO).toInt(),
                width = (image.width * FACE_WIDTH_RATIO).toInt(),
                height = (image.height * FACE_HEIGHT_RATIO).toInt(),
            )

            private fun sampleLuminances(image: BufferedImage, region: PixelRegion, label: String, face: String): List<Double> {
                val values = mutableListOf<Double>()
                val rgbs = mutableListOf<Rgb>()
                for (y in region.top until region.bottom step SAMPLE_STEP) {
                    for (x in region.left until region.right step SAMPLE_STEP) {
                        val rgb = Rgb.fromArgb(image.getRGB(x, y))
                        if (rgb.luminance >= MIN_LUMINANCE && rgb.channelSpread <= MAX_CHANNEL_SPREAD) {
                            values += rgb.luminance
                            rgbs += rgb
                        }
                    }
                }
                println("ColorProgress face-shading $label $face region: samples=${values.size}, examples=${rgbs.take(12)}")
                check(values.size >= MIN_SAMPLES) {
                    "Not enough $face-face samples in $label: ${values.size} (need $MIN_SAMPLES). Region=$region"
                }
                return values
            }

            private fun median(values: List<Double>): Double {
                val sorted = values.sorted()
                val mid = sorted.size / 2
                return if (sorted.size % 2 == 0) {
                    (sorted[mid - 1] + sorted[mid]) / 2.0
                } else {
                    sorted[mid]
                }
            }
        }
    }

    private data class Rgb(val red: Int, val green: Int, val blue: Int) {
        val luminance: Double = 0.299 * red + 0.587 * green + 0.114 * blue
        val channelSpread: Int = maxOf(abs(red - green), abs(red - blue), abs(green - blue))

        override fun toString(): String = "Rgb($red,$green,$blue)"

        companion object {
            fun fromArgb(argb: Int): Rgb = Rgb(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)
        }
    }

    companion object {
        private const val CLEAR_MIN = -10
        private const val CLEAR_MAX = 10
        private const val CLEAR_Y_MIN = 60
        private const val CLEAR_Y_MAX = 80
        private const val FLOOR_MIN = -10
        private const val FLOOR_MAX = 10
        private const val FLOOR_Y = 64
        private const val CUBE_MIN = 0
        private const val CUBE_MAX = 2
        private const val CUBE_Y_MIN = 65
        private const val CUBE_Y_MAX = 67
        private const val CUBE_LOOK_AT_X = 1
        private const val CUBE_LOOK_AT_Y = 67
        private const val CUBE_LOOK_AT_Z = 1
        private const val CAMERA_X = 1.0
        private const val CAMERA_Y = 72.0
        private const val CAMERA_Z = -5.0

        private const val TOP_FACE_LEFT_RATIO = 0.445
        private const val TOP_FACE_TOP_RATIO = 0.417
        private const val SIDE_FACE_LEFT_RATIO = 0.445
        private const val SIDE_FACE_TOP_RATIO = 0.583
        private const val FACE_WIDTH_RATIO = 0.117
        private const val FACE_HEIGHT_RATIO = 0.125

        private const val SAMPLE_STEP = 2
        private const val MIN_SAMPLES = 24
        private const val MIN_LUMINANCE = 80.0
        private const val MAX_CHANNEL_SPREAD = 50
        private const val ALL_UNLOCKED_MASK = 65535
        private const val RATIO_TOLERANCE = 0.05
    }
}
