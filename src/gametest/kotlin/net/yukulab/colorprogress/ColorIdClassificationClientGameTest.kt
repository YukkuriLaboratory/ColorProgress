package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.ShaderpackDeployer
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.network.ColorAssignmentSync
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelSample
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.SHADER_RELOAD_TICKS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.nio.file.Files

class ColorIdClassificationClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        check(FabricLoader.getInstance().isModLoaded("iris")) { "Iris is not loaded in the client game test runtime" }
        check(FabricLoader.getInstance().isModLoaded("sodium")) { "Sodium is not loaded in the client game test runtime" }

        context.worldBuilder().create().use { singleplayer ->
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val player = singleplayer.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, 0.5, 66.0, -4.5, emptySet(), 0.0F, 0.0F, false)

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
                    for (x in -6..-1) {
                        for (y in 65..69) {
                            level.setBlockAndUpdate(
                                BlockPos(x, y, 3),
                                Blocks.COPPER_BLOCK.weathering().unaffected().defaultBlockState(),
                            )
                        }
                    }
                    for (x in 1..6) {
                        for (y in 66..69) {
                            level.setBlockAndUpdate(BlockPos(x, y, 3), Blocks.OAK_PLANKS.defaultBlockState())
                        }
                        level.setBlockAndUpdate(BlockPos(x, 65, 3), Blocks.DIRT.defaultBlockState())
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
            context.input.lookAt(BlockPos(0, 67, 3))
            singleplayer.connection.waitForChunksRender()

            setIrisShadersEnabled(context, true)
            applyMask(context, 65535)
            singleplayer.connection.waitForChunksRender(false)
            val sanityScreenshot = takeScreenshot(context, "cls-sanity")
            val sanityImage = readScreenshot(sanityScreenshot)

            val (copperSamples, plankSamples) = selectSamples(sanityImage)
            check(copperSamples.size >= MIN_SAMPLES) {
                "Insufficient copper samples: ${copperSamples.size} (need $MIN_SAMPLES)"
            }
            check(plankSamples.size >= MIN_SAMPLES) {
                "Insufficient plank/dirt samples: ${plankSamples.size} (need $MIN_SAMPLES)"
            }

            println(
                "ColorProgress id-classification sample counts: " +
                    "copper=${copperSamples.size}, planks/dirt=${plankSamples.size}",
            )
            println(
                "ColorProgress id-classification copper examples: " +
                    "${copperSamples.take(EXAMPLE_COUNT).map { it.color }}",
            )
            println(
                "ColorProgress id-classification planks/dirt examples: " +
                    "${plankSamples.take(EXAMPLE_COUNT).map { it.color }}",
            )
            println(
                "ColorProgress id-classification hue ranges: " +
                    "copper=${hueRange(copperSamples)}, planks/dirt=${hueRange(plankSamples)}",
            )

            val masks = listOf(
                "cls-locked" to 0,
                "cls-brown-only" to (1 shl 12),
                "cls-orange-only" to (1 shl 1),
                "cls-all-unlocked" to 65535,
            )
            val screenshots = mutableMapOf<String, BufferedImage>()
            for ((name, mask) in masks) {
                applyMask(context, mask)
                singleplayer.connection.waitForChunksRender(false)
                screenshots[name] = readScreenshot(takeScreenshot(context, name))
            }

            val lockedRatios = evaluateMask(
                "cls-locked",
                sanityImage,
                screenshots.getValue("cls-locked"),
                copperSamples,
                plankSamples,
            )
            println("ColorProgress id-classification evidence: $lockedRatios")

            val brownRatios = evaluateMask(
                "cls-brown-only",
                sanityImage,
                screenshots.getValue("cls-brown-only"),
                copperSamples,
                plankSamples,
            )
            println("ColorProgress id-classification evidence: $brownRatios")

            val orangeRatios = evaluateMask(
                "cls-orange-only",
                sanityImage,
                screenshots.getValue("cls-orange-only"),
                copperSamples,
                plankSamples,
            )
            println("ColorProgress id-classification evidence: $orangeRatios")

            val allUnlockedRatios = evaluateMask(
                "cls-all-unlocked",
                sanityImage,
                screenshots.getValue("cls-all-unlocked"),
                copperSamples,
                plankSamples,
            )
            println("ColorProgress id-classification evidence: $allUnlockedRatios")

            val failures = mutableListOf<String>()

            if (lockedRatios.copperGrayRatio < GRAY_RATIO || lockedRatios.plankGrayRatio < GRAY_RATIO) {
                failures += "A1 locked: both sets should be gray, got copperGray=${lockedRatios.copperGrayRatio}, " +
                    "plankGray=${lockedRatios.plankGrayRatio}"
            }

            if (brownRatios.copperGrayRatio < COPPER_BROWN_GRAY_RATIO) {
                failures += "A2 brown-only: copper should stay gray, got copperGray=${brownRatios.copperGrayRatio}"
            }
            if (brownRatios.plankRestoredRatio < RESTORED_RATIO) {
                failures += "A2 brown-only: planks/dirt should be restored, got plankRestored=${brownRatios.plankRestoredRatio}"
            }

            if (orangeRatios.copperRestoredRatio < RESTORED_RATIO) {
                failures += "A3 orange-only: copper should be restored, got copperRestored=${orangeRatios.copperRestoredRatio}"
            }
            if (orangeRatios.plankGrayRatio < GRAY_RATIO) {
                failures += "A3 orange-only: planks/dirt should stay gray, got plankGray=${orangeRatios.plankGrayRatio}"
            }

            if (!allUnlockedRatios.allWithin4) {
                failures += "A4 all-unlocked: all sampled pixels should be within 4 of sanity, " +
                    "got within4=${allUnlockedRatios.within4Count}/${allUnlockedRatios.totalCount}"
            }

            check(failures.isEmpty()) { failures.joinToString("\n") }

            val copperId = Identifier.withDefaultNamespace("copper_block")
            try {
                applyMask(context, 1 shl 12)
                singleplayer.connection.waitForChunksRender(false)

                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        ColorOverrides.set(copperId, DyeColor.BROWN)
                        ColorAssignmentSync.broadcast(server)
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                context.waitTicks(SHADER_RELOAD_TICKS)

                val overrideScreenshot = readScreenshot(takeScreenshot(context, "cls-override-brown-only"))
                val overrideLine = lookupCopperBlockLine()
                val overrideRatios = evaluateMask(
                    "cls-override-brown-only",
                    sanityImage,
                    overrideScreenshot,
                    copperSamples,
                    plankSamples,
                )
                println("ColorProgress override evidence: $overrideRatios")
                println("ColorProgress override evidence: copper_block line=$overrideLine")

                val overrideCopperColoredRatio = 1.0 - overrideRatios.copperGrayRatio
                check(overrideCopperColoredRatio >= 0.95) {
                    "S6 override: copper should be restored, got colored=${(overrideCopperColoredRatio * 100).toInt()}% " +
                        "(${overrideRatios.copperCount - overrideRatios.copperGrayCount}/${overrideRatios.copperCount})"
                }
                check(overrideLine.startsWith("block.20012=")) {
                    "S6 override: copper_block should be on block.20012 line, got $overrideLine"
                }

                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        ColorOverrides.remove(copperId)
                        ColorAssignmentSync.broadcast(server)
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                context.waitTicks(SHADER_RELOAD_TICKS)

                val removedScreenshot = readScreenshot(takeScreenshot(context, "cls-override-removed"))
                val removedLine = lookupCopperBlockLine()
                val removedRatios = evaluateMask(
                    "cls-override-removed",
                    sanityImage,
                    removedScreenshot,
                    copperSamples,
                    plankSamples,
                )
                println("ColorProgress override-removal evidence: $removedRatios")
                println("ColorProgress override-removal evidence: copper_block line=$removedLine")

                check(removedRatios.copperGrayRatio >= 0.98) {
                    "S6 removal: copper should be gray, got gray=${(removedRatios.copperGrayRatio * 100).toInt()}% " +
                        "(${removedRatios.copperGrayCount}/${removedRatios.copperCount})"
                }
                check(removedLine.startsWith("block.20001=")) {
                    "S6 removal: copper_block should be back on block.20001 line, got $removedLine"
                }
            } finally {
                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        ColorOverrides.remove(copperId)
                        ColorAssignmentSync.broadcast(server)
                    },
                )
            }
        }

        context.waitForScreen(TitleScreen::class.java)
    }

    private fun selectSamples(sanity: BufferedImage): Pair<List<PixelSample>, List<PixelSample>> {
        val copper = mutableListOf<PixelSample>()
        val planks = mutableListOf<PixelSample>()
        val midX = sanity.width / 2
        // Looking toward +z puts world -x (copper) on the screen's right.
        for (y in sanity.height / 5 until sanity.height * 4 / 5 step COPPER_STEP) {
            for (x in midX until sanity.width step COPPER_STEP) {
                val rgb = Rgb.fromArgb(sanity.getRGB(x, y))
                if (rgb.red > rgb.green && rgb.red > rgb.blue && rgb.red - rgb.blue >= COPPER_RED_BLUE_GAP) {
                    copper += PixelSample(x, y, rgb)
                }
            }
        }
        for (y in sanity.height / 5 until sanity.height * 4 / 5 step PLANK_STEP) {
            for (x in 0 until midX step PLANK_STEP) {
                val rgb = Rgb.fromArgb(sanity.getRGB(x, y))
                if (rgb.red > rgb.green && rgb.red > rgb.blue && rgb.channelSpread >= PLANK_MIN_CHANNEL_SPREAD) {
                    planks += PixelSample(x, y, rgb)
                }
            }
        }
        return copper to planks
    }

    private fun hueRange(samples: List<PixelSample>): Pair<Float, Float> {
        val hues = samples.map {
            java.awt.Color.RGBtoHSB(it.color.red, it.color.green, it.color.blue, null)[0] * 360f
        }.sorted()
        return (hues.firstOrNull() ?: 0f) to (hues.lastOrNull() ?: 0f)
    }

    private fun evaluateMask(
        maskName: String,
        sanity: BufferedImage,
        masked: BufferedImage,
        copperSamples: List<PixelSample>,
        plankSamples: List<PixelSample>,
    ): MaskRatios {
        check(sanity.width == masked.width && sanity.height == masked.height) {
            "Screenshot dimensions differ for $maskName: ${sanity.width}x${sanity.height} vs ${masked.width}x${masked.height}"
        }

        var copperGray = 0
        var copperRestored = 0
        var copperWithin4 = 0
        for (sample in copperSamples) {
            val after = Rgb.fromArgb(masked.getRGB(sample.x, sample.y))
            if (after.channelSpread <= GRAY_CHANNEL_SPREAD) copperGray++
            if (sample.color.maxChannelDifference(after) <= RESTORED_MAX_DIFF) copperRestored++
            if (sample.color.maxChannelDifference(after) <= PASSTHROUGH_MAX_DIFF) copperWithin4++
        }

        var plankGray = 0
        var plankRestored = 0
        var plankWithin4 = 0
        for (sample in plankSamples) {
            val after = Rgb.fromArgb(masked.getRGB(sample.x, sample.y))
            if (after.channelSpread <= GRAY_CHANNEL_SPREAD) plankGray++
            if (sample.color.maxChannelDifference(after) <= RESTORED_MAX_DIFF) plankRestored++
            if (sample.color.maxChannelDifference(after) <= PASSTHROUGH_MAX_DIFF) plankWithin4++
        }

        val within4Count = copperWithin4 + plankWithin4
        val totalCount = copperSamples.size + plankSamples.size
        return MaskRatios(
            maskName = maskName,
            copperGrayRatio = copperGray.toDouble() / copperSamples.size,
            copperRestoredRatio = copperRestored.toDouble() / copperSamples.size,
            plankGrayRatio = plankGray.toDouble() / plankSamples.size,
            plankRestoredRatio = plankRestored.toDouble() / plankSamples.size,
            allWithin4 = within4Count == totalCount,
            copperGrayCount = copperGray,
            copperCount = copperSamples.size,
            copperRestoredCount = copperRestored,
            plankGrayCount = plankGray,
            plankCount = plankSamples.size,
            plankRestoredCount = plankRestored,
            within4Count = within4Count,
            totalCount = totalCount,
        )
    }

    private fun lookupCopperBlockLine(): String {
        val path = ShaderpackDeployer.packDirectory().resolve("shaders/block.properties")
        val content = Files.readString(path)
        return content.lineSequence()
            .filter { it.contains("minecraft:copper_block") }
            .firstOrNull()
            ?: throw AssertionError("minecraft:copper_block not found in block.properties")
    }

    private data class MaskRatios(
        val maskName: String,
        val copperGrayRatio: Double,
        val copperRestoredRatio: Double,
        val plankGrayRatio: Double,
        val plankRestoredRatio: Double,
        val allWithin4: Boolean,
        val copperGrayCount: Int,
        val copperCount: Int,
        val copperRestoredCount: Int,
        val plankGrayCount: Int,
        val plankCount: Int,
        val plankRestoredCount: Int,
        val within4Count: Int,
        val totalCount: Int,
    ) {
        override fun toString(): String = buildString {
            append("mask=$maskName ")
            append("copperGray=${percent(copperGrayRatio)} ($copperGrayCount/$copperCount) ")
            append("copperRestored=${percent(copperRestoredRatio)} ($copperRestoredCount/$copperCount) ")
            append("plankGray=${percent(plankGrayRatio)} ($plankGrayCount/$plankCount) ")
            append("plankRestored=${percent(plankRestoredRatio)} ($plankRestoredCount/$plankCount) ")
            append("allWithin4=$allWithin4 ($within4Count/$totalCount)")
        }

        private fun percent(ratio: Double): String = "${(ratio * 100).toInt()}%"
    }

    companion object {
        private const val MIN_SAMPLES = 48
        private const val EXAMPLE_COUNT = 6
        private const val COPPER_STEP = 8
        private const val PLANK_STEP = 8
        private const val COPPER_RED_BLUE_GAP = 40
        private const val PLANK_MIN_CHANNEL_SPREAD = 30
        private const val GRAY_CHANNEL_SPREAD = 12
        private const val RESTORED_MAX_DIFF = 8
        private const val PASSTHROUGH_MAX_DIFF = 4
        private const val GRAY_RATIO = 0.98
        private const val COPPER_BROWN_GRAY_RATIO = 0.98
        private const val RESTORED_RATIO = 0.95
    }
}
