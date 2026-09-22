package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.decoration.ItemFrame
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.network.ColorAssignmentSync
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelSample
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.SHADER_STATE_TIMEOUT_TICKS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.WATER_BLUE_DOMINANCE
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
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
                    player.teleportTo(level, 0.5, 67.0, -4.5, emptySet(), 0.0F, 0.0F, false)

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

                    val itemFrame = ItemFrame(level, BlockPos(-3, 67, 2), Direction.NORTH)
                    itemFrame.setItem(ItemStack(Blocks.COPPER_BLOCK.weathering().unaffected()), false)
                    val fixedField = ItemFrame::class.java.getDeclaredField("fixed")
                    fixedField.isAccessible = true
                    fixedField.setBoolean(itemFrame, true)
                    check(level.addFreshEntity(itemFrame)) { "Failed to add item frame" }

                    val chestPos = BlockPos(4, 66, 2)
                    level.setBlockAndUpdate(chestPos.below(), Blocks.CONCRETE.white().defaultBlockState())
                    level.setBlockAndUpdate(
                        chestPos,
                        Blocks.CHEST.defaultBlockState()
                            .setValue(ChestBlock.FACING, Direction.NORTH)
                            .setValue(BlockStateProperties.WATERLOGGED, false),
                    )

                    for (x in 0..3) {
                        for (z in -1..2) {
                            val state = if (x in 1..2 && z in 0..1) {
                                Blocks.WATER.defaultBlockState()
                            } else {
                                Blocks.STONE.defaultBlockState()
                            }
                            level.setBlockAndUpdate(BlockPos(x, 65, z), state)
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
            context.input.lookAt(BlockPos(0, 66, 3))
            singleplayer.connection.waitForChunksRender()

            setShaderState(context, 65535, true)
            singleplayer.connection.waitForChunksRender(false)
            waitForSceneCompiledAndVisible(context, BlockPos(-3, 67, 3))
            waitForSceneCompiledAndVisible(context, BlockPos(4, 66, 3))
            // Exact color comparisons need a settled camera baseline, not merely compiled terrain.
            context.waitTicks(20)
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
                waitForSceneCompiledAndVisible(context, BlockPos(-3, 67, 3))
                waitForSceneCompiledAndVisible(context, BlockPos(4, 66, 3))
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

            val itemFrameSamples = selectItemFrameSamples(sanityImage)
            val chestSamples = selectChestSamples(sanityImage)
            val waterSamples = selectWaterSamples(sanityImage)
            check(itemFrameSamples.size >= MIN_ITEM_FRAME_SAMPLES) {
                "Insufficient item-frame samples: ${itemFrameSamples.size} (need $MIN_ITEM_FRAME_SAMPLES)"
            }
            check(chestSamples.size >= MIN_CHEST_SAMPLES) {
                "Insufficient chest samples: ${chestSamples.size} (need $MIN_CHEST_SAMPLES)"
            }
            check(waterSamples.size >= MIN_WATER_SAMPLES) {
                "Insufficient water samples: ${waterSamples.size} (need $MIN_WATER_SAMPLES)"
            }

            val itemFrameEvidence = evaluateEntityMask(
                "itemframe",
                itemFrameSamples,
                screenshots,
                sanityImage,
            )
            println("ColorProgress itemframe evidence: $itemFrameEvidence")

            val chestEvidence = evaluateEntityMask(
                "chest",
                chestSamples,
                screenshots,
                sanityImage,
            )
            println("ColorProgress chest evidence: $chestEvidence")

            val waterEvidence = evaluateWaterMask(
                waterSamples,
                screenshots,
            )
            println("ColorProgress water evidence: $waterEvidence")

            if (itemFrameEvidence.brownGrayRatio < ENTITY_GRAY_RATIO) {
                failures += "A5 item-frame brown-only: framed copper should stay gray, " +
                    "got brownGray=${itemFrameEvidence.brownGrayRatio}"
            }
            if (itemFrameEvidence.orangeRestoredRatio < ENTITY_RESTORED_RATIO) {
                failures += "A5 item-frame orange-only: framed copper should be restored, " +
                    "got orangeRestored=${itemFrameEvidence.orangeRestoredRatio}"
            }

            if (chestEvidence.brownRestoredRatio < ENTITY_RESTORED_RATIO) {
                failures += "A6 chest brown-only: chest should be restored, " +
                    "got brownRestored=${chestEvidence.brownRestoredRatio}"
            }
            if (chestEvidence.orangeGrayRatio < ENTITY_GRAY_RATIO) {
                failures += "A6 chest orange-only: chest should stay gray, " +
                    "got orangeGray=${chestEvidence.orangeGrayRatio}"
            }

            if (waterEvidence.brownLeakCount > 0) {
                failures += "A7 water brown-only: water region leaked brown pixels, " +
                    "leaks=${waterEvidence.brownLeakCount}"
            }
            if (waterEvidence.orangeLeakCount > 0) {
                failures += "A7 water orange-only: water region leaked orange pixels, " +
                    "leaks=${waterEvidence.orangeLeakCount}"
            }

            check(failures.isEmpty()) { failures.joinToString("\n") }

            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    for (x in 1..2) {
                        for (z in 0..1) {
                            server.overworld().setBlockAndUpdate(BlockPos(x, 64, z), Blocks.OAK_PLANKS.defaultBlockState())
                        }
                    }
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 66, 3))
            singleplayer.connection.waitForChunksRender()
            applyMask(context, 1 shl 12)
            waitForSceneCompiledAndVisible(context, BlockPos(1, 64, 0))
            val wetBrown = readScreenshot(takeScreenshot(context, "cls-wet-planks-brown"))
            applyMask(context, 1 shl 1)
            waitForSceneCompiledAndVisible(context, BlockPos(1, 64, 0))
            val wetOrange = readScreenshot(takeScreenshot(context, "cls-wet-planks-orange"))
            val wetSamples = mutableListOf<PixelSample>()
            for (y in 320 until 345 step 2) {
                for (x in 280 until 360 step 2) {
                    wetSamples += PixelSample(x, y, Rgb.fromArgb(wetBrown.getRGB(x, y)))
                }
            }
            val wetFollowingBrown = wetSamples.count {
                it.color.channelSpread > GRAY_CHANNEL_SPREAD &&
                    Rgb.fromArgb(wetOrange.getRGB(it.x, it.y)).channelSpread <= GRAY_CHANNEL_SPREAD
            }
            val wetWrongWarm = wetSamples.count { it.color.red > it.color.blue + WATER_BLUE_DOMINANCE }
            println(
                "ColorProgress water evidence: submergedPlanksBrown=${wetFollowingBrown * 100 / wetSamples.size}% " +
                    "($wetFollowingBrown/${wetSamples.size}) wrongWarm=$wetWrongWarm " +
                    "RGB=${wetSamples.take(6)}",
            )
            check(wetSamples.size >= MIN_WATER_SAMPLES) { "Insufficient submerged plank samples: ${wetSamples.size}" }
            // Locked translucent water legitimately mutes the planks behind it; only wrong warm leaks are failures.
            check(wetWrongWarm == 0) {
                "A7 submerged planks: wrongWarm=$wetWrongWarm/${wetSamples.size}"
            }

            val copperId = Identifier.withDefaultNamespace("copper_block")
            try {
                applyMask(context, 1 shl 12)
                singleplayer.connection.waitForChunksRender(false)

                val beforeOverride = context.computeOnClient(FailableFunction { IrisReloader.reloadCount })
                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        ColorOverrides.set(copperId, DyeColor.BROWN)
                        ColorAssignmentSync.broadcast(server)
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                try {
                    context.waitFor(
                        java.util.function.Predicate<net.minecraft.client.Minecraft> {
                            IrisReloader.reloadCount > beforeOverride && IrisReloader.isIdle
                        },
                        SHADER_STATE_TIMEOUT_TICKS,
                    )
                } catch (cause: AssertionError) {
                    val diagnostics = context.computeOnClient(
                        FailableFunction {
                            "reloadCount(before=$beforeOverride, current=${IrisReloader.reloadCount}), " +
                                "isIdle=${IrisReloader.isIdle}"
                        },
                    )
                    throw AssertionError(
                        "Copper override reload timed out after ${SHADER_STATE_TIMEOUT_TICKS}t: $diagnostics",
                        cause,
                    )
                }
                context.waitTicks(3)

                waitForSceneCompiledAndVisible(context, BlockPos(-3, 67, 3))
                waitForSceneCompiledAndVisible(context, BlockPos(1, 64, 0))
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

                val beforeRemoval = context.computeOnClient(FailableFunction { IrisReloader.reloadCount })
                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        ColorOverrides.remove(copperId)
                        ColorAssignmentSync.broadcast(server)
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                try {
                    context.waitFor(
                        java.util.function.Predicate<net.minecraft.client.Minecraft> {
                            IrisReloader.reloadCount > beforeRemoval && IrisReloader.isIdle
                        },
                        SHADER_STATE_TIMEOUT_TICKS,
                    )
                } catch (cause: AssertionError) {
                    val diagnostics = context.computeOnClient(
                        FailableFunction {
                            "reloadCount(before=$beforeRemoval, current=${IrisReloader.reloadCount}), " +
                                "isIdle=${IrisReloader.isIdle}"
                        },
                    )
                    throw AssertionError(
                        "Copper override removal reload timed out after ${SHADER_STATE_TIMEOUT_TICKS}t: $diagnostics",
                        cause,
                    )
                }
                context.waitTicks(3)

                waitForSceneCompiledAndVisible(context, BlockPos(-3, 67, 3))
                waitForSceneCompiledAndVisible(context, BlockPos(1, 64, 0))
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

    private fun selectItemFrameSamples(sanity: BufferedImage): List<PixelSample> {
        val samples = mutableListOf<PixelSample>()
        // Interior of the copper item, excluding the wooden frame and copper wall.
        val left = sanity.width * 604 / 854
        val right = sanity.width * 619 / 854
        val top = sanity.height * 183 / 480
        val bottom = sanity.height * 198 / 480
        for (y in top until bottom step ITEM_FRAME_STEP) {
            for (x in left until right step ITEM_FRAME_STEP) {
                val rgb = Rgb.fromArgb(sanity.getRGB(x, y))
                if (rgb.red > rgb.green + ITEM_FRAME_MIN_RED_GREEN_GAP &&
                    rgb.red > rgb.blue + ITEM_FRAME_MIN_RED_BLUE_GAP &&
                    rgb.channelSpread >= ITEM_FRAME_MIN_CHANNEL_SPREAD
                ) {
                    samples += PixelSample(x, y, rgb)
                }
            }
        }
        return samples
    }

    private fun selectChestSamples(sanity: BufferedImage): List<PixelSample> {
        val samples = mutableListOf<PixelSample>()
        val left = sanity.width * 145 / 854
        val right = sanity.width * 183 / 854
        val top = sanity.height * 257 / 480
        val bottom = sanity.height * 287 / 480
        for (y in top until bottom step CHEST_STEP) {
            for (x in left until right step CHEST_STEP) {
                val rgb = Rgb.fromArgb(sanity.getRGB(x, y))
                if (rgb.red > rgb.green &&
                    rgb.red > rgb.blue &&
                    rgb.channelSpread >= CHEST_MIN_CHANNEL_SPREAD
                ) {
                    samples += PixelSample(x, y, rgb)
                }
            }
        }
        return samples
    }

    private fun selectWaterSamples(sanity: BufferedImage): List<PixelSample> {
        val samples = mutableListOf<PixelSample>()
        val left = sanity.width * 3 / 16
        val right = sanity.width * 7 / 16
        val top = sanity.height * 5 / 8
        val bottom = sanity.height * 17 / 20
        for (y in top until bottom step WATER_STEP) {
            for (x in left until right step WATER_STEP) {
                val rgb = Rgb.fromArgb(sanity.getRGB(x, y))
                if (rgb.blue - maxOf(rgb.red, rgb.green) >= WATER_BLUE_DOMINANCE) {
                    samples += PixelSample(x, y, rgb)
                }
            }
        }
        return samples
    }

    private fun evaluateEntityMask(
        name: String,
        samples: List<PixelSample>,
        screenshots: Map<String, BufferedImage>,
        sanity: BufferedImage,
    ): EntityMaskRatios {
        val locked = screenshots.getValue("cls-locked")
        val brown = screenshots.getValue("cls-brown-only")
        val orange = screenshots.getValue("cls-orange-only")
        val allUnlocked = screenshots.getValue("cls-all-unlocked")

        var brownGray = 0
        var brownRestored = 0
        var orangeGray = 0
        var orangeRestored = 0
        var allWithin4 = 0

        for (sample in samples) {
            val before = sample.color
            val brownAfter = Rgb.fromArgb(brown.getRGB(sample.x, sample.y))
            val orangeAfter = Rgb.fromArgb(orange.getRGB(sample.x, sample.y))
            val allAfter = Rgb.fromArgb(allUnlocked.getRGB(sample.x, sample.y))

            if (brownAfter.channelSpread <= GRAY_CHANNEL_SPREAD) brownGray++
            if (before.maxChannelDifference(brownAfter) <= RESTORED_MAX_DIFF) brownRestored++
            if (orangeAfter.channelSpread <= GRAY_CHANNEL_SPREAD) orangeGray++
            if (before.maxChannelDifference(orangeAfter) <= RESTORED_MAX_DIFF) orangeRestored++
            if (before.maxChannelDifference(allAfter) <= PASSTHROUGH_MAX_DIFF) allWithin4++
        }

        return EntityMaskRatios(
            name = name,
            brownGrayRatio = brownGray.toDouble() / samples.size,
            brownRestoredRatio = brownRestored.toDouble() / samples.size,
            orangeGrayRatio = orangeGray.toDouble() / samples.size,
            orangeRestoredRatio = orangeRestored.toDouble() / samples.size,
            allWithin4Ratio = allWithin4.toDouble() / samples.size,
            sampleCount = samples.size,
            brownGrayCount = brownGray,
            brownRestoredCount = brownRestored,
            orangeGrayCount = orangeGray,
            orangeRestoredCount = orangeRestored,
            allWithin4Count = allWithin4,
            representativeRgb = samples.map { it.color }.distinct().take(6),
        )
    }

    private fun evaluateWaterMask(samples: List<PixelSample>, screenshots: Map<String, BufferedImage>): WaterEvidence {
        val locked = screenshots.getValue("cls-locked")
        val brown = screenshots.getValue("cls-brown-only")
        val orange = screenshots.getValue("cls-orange-only")
        val allUnlocked = screenshots.getValue("cls-all-unlocked")

        var brownLeakCount = 0
        var orangeLeakCount = 0
        var allWithin4 = 0
        val leaks = mutableListOf<Pair<Int, Int>>()

        for (sample in samples) {
            val lockedAfter = Rgb.fromArgb(locked.getRGB(sample.x, sample.y))
            val brownAfter = Rgb.fromArgb(brown.getRGB(sample.x, sample.y))
            val orangeAfter = Rgb.fromArgb(orange.getRGB(sample.x, sample.y))
            val allAfter = Rgb.fromArgb(allUnlocked.getRGB(sample.x, sample.y))

            if (brownAfter.channelSpread > GRAY_CHANNEL_SPREAD) {
                brownLeakCount++
                leaks += sample.x to sample.y
            }
            if (orangeAfter.channelSpread > GRAY_CHANNEL_SPREAD) {
                orangeLeakCount++
                leaks += sample.x to sample.y
            }
            if (sample.color.maxChannelDifference(lockedAfter) <= PASSTHROUGH_MAX_DIFF &&
                sample.color.maxChannelDifference(allAfter) <= PASSTHROUGH_MAX_DIFF
            ) {
                allWithin4++
            }
        }

        return WaterEvidence(
            sampleCount = samples.size,
            brownLeakCount = brownLeakCount,
            orangeLeakCount = orangeLeakCount,
            allWithin4Count = allWithin4,
            representativeRgb = samples.map { it.color }.distinct().take(6),
            leakCoordinates = leaks.take(12),
        )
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

    private data class EntityMaskRatios(
        val name: String,
        val brownGrayRatio: Double,
        val brownRestoredRatio: Double,
        val orangeGrayRatio: Double,
        val orangeRestoredRatio: Double,
        val allWithin4Ratio: Double,
        val sampleCount: Int,
        val brownGrayCount: Int,
        val brownRestoredCount: Int,
        val orangeGrayCount: Int,
        val orangeRestoredCount: Int,
        val allWithin4Count: Int,
        val representativeRgb: List<Rgb>,
    ) {
        override fun toString(): String = buildString {
            append("entity=$name ")
            append("brownGray=${percent(brownGrayRatio)} ($brownGrayCount/$sampleCount) ")
            append("brownRestored=${percent(brownRestoredRatio)} ($brownRestoredCount/$sampleCount) ")
            append("orangeGray=${percent(orangeGrayRatio)} ($orangeGrayCount/$sampleCount) ")
            append("orangeRestored=${percent(orangeRestoredRatio)} ($orangeRestoredCount/$sampleCount) ")
            append("allWithin4=${percent(allWithin4Ratio)} ($allWithin4Count/$sampleCount) ")
            append("RGB=$representativeRgb")
        }

        private fun percent(ratio: Double): String = "${(ratio * 100).toInt()}%"
    }

    private data class WaterEvidence(
        val sampleCount: Int,
        val brownLeakCount: Int,
        val orangeLeakCount: Int,
        val allWithin4Count: Int,
        val representativeRgb: List<Rgb>,
        val leakCoordinates: List<Pair<Int, Int>>,
    ) {
        override fun toString(): String = buildString {
            append("samples=$sampleCount ")
            append("brownLeaks=$brownLeakCount ")
            append("orangeLeaks=$orangeLeakCount ")
            append("allWithin4=$allWithin4Count ")
            append("RGB=$representativeRgb ")
            append("leaks=$leakCoordinates")
        }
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

        private const val MIN_ITEM_FRAME_SAMPLES = 24
        private const val MIN_CHEST_SAMPLES = 48
        private const val MIN_WATER_SAMPLES = 48
        private const val ITEM_FRAME_STEP = 1
        private const val CHEST_STEP = 2
        private const val WATER_STEP = 6
        private const val ITEM_FRAME_MIN_RED_GREEN_GAP = 20
        private const val ITEM_FRAME_MIN_RED_BLUE_GAP = 40
        private const val ITEM_FRAME_MIN_CHANNEL_SPREAD = 40
        private const val CHEST_MIN_CHANNEL_SPREAD = 30
        private const val ENTITY_GRAY_RATIO = 0.95
        private const val ENTITY_RESTORED_RATIO = 0.95
    }
}
