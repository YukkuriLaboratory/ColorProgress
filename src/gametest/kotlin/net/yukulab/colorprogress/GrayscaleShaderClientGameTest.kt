package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LeavesBlock
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.ALTAR_LEAF_REGION_LEFT
import net.yukulab.colorprogress.support.ClientShaderTestSupport.ALTAR_MAX_COLOR_DIFFERENCE
import net.yukulab.colorprogress.support.ClientShaderTestSupport.ALTAR_MIN_CHANNEL_SPREAD
import net.yukulab.colorprogress.support.ClientShaderTestSupport.ALTAR_REGION_BOTTOM
import net.yukulab.colorprogress.support.ClientShaderTestSupport.ALTAR_REGION_LEFT
import net.yukulab.colorprogress.support.ClientShaderTestSupport.ALTAR_REGION_RIGHT
import net.yukulab.colorprogress.support.ClientShaderTestSupport.ALTAR_REGION_TOP
import net.yukulab.colorprogress.support.ClientShaderTestSupport.ALTAR_SAMPLE_STEP
import net.yukulab.colorprogress.support.ClientShaderTestSupport.ENTITY_SAMPLE_STEP
import net.yukulab.colorprogress.support.ClientShaderTestSupport.GRAYSCALE_TOLERANCE
import net.yukulab.colorprogress.support.ClientShaderTestSupport.LILY_PAD_GREEN_DOMINANCE
import net.yukulab.colorprogress.support.ClientShaderTestSupport.LILY_PAD_GREEN_GAIN
import net.yukulab.colorprogress.support.ClientShaderTestSupport.LILY_PAD_SAMPLE_STEP
import net.yukulab.colorprogress.support.ClientShaderTestSupport.NEIGHBOR_REGION_BOTTOM
import net.yukulab.colorprogress.support.ClientShaderTestSupport.NEIGHBOR_REGION_LEFT
import net.yukulab.colorprogress.support.ClientShaderTestSupport.NEIGHBOR_REGION_RIGHT
import net.yukulab.colorprogress.support.ClientShaderTestSupport.NEIGHBOR_REGION_TOP
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelEvidence
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelSample
import net.yukulab.colorprogress.support.ClientShaderTestSupport.RED_DOMINANCE
import net.yukulab.colorprogress.support.ClientShaderTestSupport.RED_GAIN
import net.yukulab.colorprogress.support.ClientShaderTestSupport.REQUIRED_ALTAR_NEIGHBOR_PIXELS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.REQUIRED_ALTAR_SATURATED_PIXELS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.REQUIRED_ENTITY_EVIDENCE_PIXELS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.REQUIRED_EVIDENCE_PIXELS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.REQUIRED_LILY_PAD_SAMPLES
import net.yukulab.colorprogress.support.ClientShaderTestSupport.REQUIRED_LILY_PAD_TRANSITIONS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.REQUIRED_WORLD_PIXELS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.SAMPLE_STEP
import net.yukulab.colorprogress.support.ClientShaderTestSupport.WATER_BLUE_DOMINANCE
import net.yukulab.colorprogress.support.ClientShaderTestSupport.WORLD_COLOR_DOMINANCE
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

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

            setShaderState(context, 0, enableShaders = true)
            waitForSceneCompiledAndVisible(context, BlockPos(0, 65, 1))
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

            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val player = singleplayer.connection.serverPlayer
                    player.teleportTo(level, 0.5, 69.0, -4.5, emptySet(), 0.0F, 25.0F, false)
                    level.getEntities(EntityTypes.SHEEP, { true }).forEach { it.discard() }
                    buildAltarScene { pos, block -> level.setBlockAndUpdate(pos, block.defaultBlockState()) }
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 65, 1))
            singleplayer.connection.waitForChunksRender()

            setIrisShadersEnabled(context, false)
            singleplayer.connection.waitForChunksRender(false)
            val altarSanityScreenshot = takeScreenshot(context, "altar-sanity")

            setShaderState(context, 0, enableShaders = true)
            waitForSceneCompiledAndVisible(context, BlockPos(0, 65, 1))
            singleplayer.connection.waitForChunksRender(false)
            val altarLockedScreenshot = takeScreenshot(context, "altar-all-locked")

            val altarEvidence = assertAltarShaderEvidence(
                readScreenshot(altarSanityScreenshot),
                readScreenshot(altarLockedScreenshot),
            )
            println("ColorProgress altar shader screenshot evidence: $altarEvidence")

            val exemptionFailures = mutableListOf<String>()
            skyExemptionEvidence(readScreenshot(altarSanityScreenshot), readScreenshot(altarLockedScreenshot))
                ?.let { exemptionFailures += it }
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    for (x in -3..-1) {
                        for (y in 65..68) {
                            server.overworld().setBlockAndUpdate(
                                BlockPos(x, y, -1),
                                Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true),
                            )
                        }
                    }
                },
            )
            singleplayer.connection.waitForClientboundPackets()
            setIrisShadersEnabled(context, false)
            singleplayer.connection.waitForChunksRender(false)
            val leavesSanity = readScreenshot(takeScreenshot(context, "altar-through-leaves-sanity"))
            setShaderState(context, 0, enableShaders = true)
            waitForSceneCompiledAndVisible(context, BlockPos(0, 65, 1))
            singleplayer.connection.waitForChunksRender(false)
            val leavesLocked = readScreenshot(takeScreenshot(context, "altar-through-leaves-locked"))
            leafExemptionEvidence(readScreenshot(altarSanityScreenshot), leavesSanity, leavesLocked)
                ?.let { exemptionFailures += it }

            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val player = singleplayer.connection.serverPlayer
                    player.teleportTo(level, 0.5, 69.0, -4.5, emptySet(), 0.0F, 25.0F, false)
                    buildLilyPadPool { pos, block -> level.setBlockAndUpdate(pos, block.defaultBlockState()) }
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 64, 1))
            singleplayer.connection.waitForChunksRender()

            setIrisShadersEnabled(context, false)
            singleplayer.connection.waitForChunksRender(false)
            val lilySanityScreenshot = takeScreenshot(context, "lily-pad-sanity")
            val lilySanityImage = readScreenshot(lilySanityScreenshot)

            setShaderState(context, 0, enableShaders = true)
            waitForSceneCompiledAndVisible(context, BlockPos(0, 65, 1))
            singleplayer.connection.waitForChunksRender(false)
            val lilyLockedScreenshot = takeScreenshot(context, "lily-pad-all-locked")

            applyMask(context, 1 shl DyeColor.GREEN.ordinal)
            singleplayer.connection.waitForChunksRender(false)
            val lilyGreenUnlockedScreenshot = takeScreenshot(context, "lily-pad-green-unlocked")

            val lilyEvidence = assertLilyPadShaderEvidence(
                lilySanityImage,
                readScreenshot(lilyLockedScreenshot),
                readScreenshot(lilyGreenUnlockedScreenshot),
            )
            println("ColorProgress lily-pad shader screenshot evidence: $lilyEvidence")

            val foliageFailures = mutableListOf<String>()
            for ((name, block) in listOf("oak" to Blocks.OAK_LEAVES, "grass" to Blocks.GRASS_BLOCK, "cherry" to Blocks.CHERRY_LEAVES)) {
                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        val level = server.overworld()
                        for (x in -6..6) {
                            for (z in -1..7) {
                                val state = block.defaultBlockState()
                                level.setBlockAndUpdate(
                                    BlockPos(x, 65, z),
                                    if (block is LeavesBlock) state.setValue(LeavesBlock.PERSISTENT, true) else state,
                                )
                            }
                        }
                    },
                )
                singleplayer.connection.waitForClientboundPackets()
                setIrisShadersEnabled(context, false)
                singleplayer.connection.waitForChunksRender(false)
                val original = readScreenshot(takeScreenshot(context, "$name-sanity"))
                setShaderState(context, 0, enableShaders = true)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 65, 1))
                singleplayer.connection.waitForChunksRender(false)
                val locked = readScreenshot(takeScreenshot(context, "$name-locked"))
                applyMask(context, 1 shl DyeColor.GREEN.ordinal)
                singleplayer.connection.waitForChunksRender(false)
                val green = readScreenshot(takeScreenshot(context, "$name-green"))
                applyMask(context, 1 shl DyeColor.PINK.ordinal)
                singleplayer.connection.waitForChunksRender(false)
                val pink = readScreenshot(takeScreenshot(context, "$name-pink"))
                val failure = foliageEvidence(name, original, locked, green, pink)
                if (failure != null) foliageFailures += failure
            }
            check(foliageFailures.isEmpty()) { foliageFailures.joinToString("; ") }
            check(exemptionFailures.isEmpty()) { exemptionFailures.joinToString("; ") }
            val isolationFailures = mutableListOf<String>()
            val isolationCases = listOf(
                Triple("lime", Blocks.WOOL.pick(DyeColor.LIME), DyeColor.LIME to DyeColor.GREEN),
                Triple("red", Blocks.WOOL.red(), DyeColor.RED to DyeColor.PINK),
                Triple("pink", Blocks.WOOL.pick(DyeColor.PINK), DyeColor.PINK to DyeColor.RED),
                Triple("blue", Blocks.WOOL.pick(DyeColor.BLUE), DyeColor.BLUE to DyeColor.LIGHT_BLUE),
                Triple("light-blue", Blocks.WOOL.pick(DyeColor.LIGHT_BLUE), DyeColor.LIGHT_BLUE to DyeColor.BLUE),
                Triple("pale-oak", Blocks.PALE_OAK_LEAVES, DyeColor.GRAY to DyeColor.GREEN),
            )
            for ((name, block, colors) in isolationCases) {
                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        for (x in -6..6) {
                            for (z in -1..7) {
                                val state = block.defaultBlockState()
                                server.overworld().setBlockAndUpdate(
                                    BlockPos(x, 65, z),
                                    if (block is LeavesBlock) state.setValue(LeavesBlock.PERSISTENT, true) else state,
                                )
                            }
                        }
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                applyMask(context, 65535)
                singleplayer.connection.waitForChunksRender(false)
                val original = readScreenshot(takeScreenshot(context, "isolation-$name-original"))
                val sanity = if (name == "pale-oak") {
                    setIrisShadersEnabled(context, false)
                    singleplayer.connection.waitForChunksRender(false)
                    val image = readScreenshot(takeScreenshot(context, "isolation-$name-off"))
                    image
                } else {
                    original
                }
                setShaderState(context, 0, enableShaders = true)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 65, 1))
                singleplayer.connection.waitForChunksRender(false)
                val locked = readScreenshot(takeScreenshot(context, "isolation-$name-locked"))
                applyMask(context, 1 shl colors.first.ordinal)
                singleplayer.connection.waitForChunksRender(false)
                val own = readScreenshot(takeScreenshot(context, "isolation-$name-own"))
                applyMask(context, 1 shl colors.second.ordinal)
                singleplayer.connection.waitForChunksRender(false)
                val other = readScreenshot(takeScreenshot(context, "isolation-$name-other"))
                isolationEvidence(name, original, locked, own, other, sanity)?.let { isolationFailures += it }
            }
            check(isolationFailures.isEmpty()) { isolationFailures.joinToString("; ") }
        }

        context.waitForScreen(TitleScreen::class.java)
    }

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

    private fun assertAltarShaderEvidence(sanity: BufferedImage, locked: BufferedImage): String {
        check(sanity.width == locked.width && sanity.height == locked.height) {
            "Altar screenshot dimensions differ: ${sanity.width}x${sanity.height} and ${locked.width}x${locked.height}"
        }

        val retainedAltarPixels = mutableListOf<PixelEvidence>()
        val desaturatedNeighborPixels = mutableListOf<PixelEvidence>()
        for (y in ALTAR_REGION_TOP until ALTAR_REGION_BOTTOM step ALTAR_SAMPLE_STEP) {
            for (x in ALTAR_REGION_LEFT until ALTAR_REGION_RIGHT step ALTAR_SAMPLE_STEP) {
                val original = Rgb.fromArgb(sanity.getRGB(x, y))
                val allLocked = Rgb.fromArgb(locked.getRGB(x, y))
                if (
                    original.channelSpread >= ALTAR_MIN_CHANNEL_SPREAD &&
                    allLocked.channelSpread >= ALTAR_MIN_CHANNEL_SPREAD &&
                    original.maxChannelDifference(allLocked) <= ALTAR_MAX_COLOR_DIFFERENCE
                ) {
                    retainedAltarPixels += PixelEvidence(x, y, original, allLocked)
                }
            }
        }
        for (y in NEIGHBOR_REGION_TOP until NEIGHBOR_REGION_BOTTOM step ALTAR_SAMPLE_STEP) {
            for (x in NEIGHBOR_REGION_LEFT until NEIGHBOR_REGION_RIGHT step ALTAR_SAMPLE_STEP) {
                val original = Rgb.fromArgb(sanity.getRGB(x, y))
                val allLocked = Rgb.fromArgb(locked.getRGB(x, y))
                if (
                    original.red - maxOf(original.green, original.blue) >= RED_DOMINANCE &&
                    allLocked.channelSpread <= GRAYSCALE_TOLERANCE
                ) {
                    desaturatedNeighborPixels += PixelEvidence(x, y, original, allLocked)
                }
            }
        }
        check(retainedAltarPixels.size >= REQUIRED_ALTAR_SATURATED_PIXELS) {
            "Did not find enough altar pixels retaining color at mask=0: ${retainedAltarPixels.size}, " +
                "first=${retainedAltarPixels.take(16)}"
        }
        check(desaturatedNeighborPixels.size >= REQUIRED_ALTAR_NEIGHBOR_PIXELS) {
            "Did not find enough neighboring red-wool pixels desaturated at mask=0: " +
                "${desaturatedNeighborPixels.size}, first=${desaturatedNeighborPixels.take(16)}"
        }
        return "saturated altar pixels=${retainedAltarPixels.size}, " +
            "desaturated neighbor pixels=${desaturatedNeighborPixels.size}, " +
            "altarExamples=${retainedAltarPixels.take(12)}, neighborExamples=${desaturatedNeighborPixels.take(12)}"
    }

    private fun assertLilyPadShaderEvidence(sanity: BufferedImage, locked: BufferedImage, greenUnlocked: BufferedImage): String {
        check(
            sanity.width == locked.width && sanity.height == locked.height &&
                locked.width == greenUnlocked.width && locked.height == greenUnlocked.height,
        ) {
            "Lily-pad screenshot dimensions differ"
        }

        val samples = mutableListOf<LilyPadPixelEvidence>()
        val waterSamples = mutableListOf<WaterPixelEvidence>()
        for (y in sanity.height / 3 until sanity.height * 4 / 5 step LILY_PAD_SAMPLE_STEP) {
            for (x in sanity.width / 4 until sanity.width * 3 / 4 step LILY_PAD_SAMPLE_STEP) {
                val original = Rgb.fromArgb(sanity.getRGB(x, y))
                if (original.blue - maxOf(original.red, original.green) >= WATER_BLUE_DOMINANCE) {
                    waterSamples += WaterPixelEvidence(
                        x,
                        y,
                        original,
                        Rgb.fromArgb(locked.getRGB(x, y)),
                        Rgb.fromArgb(greenUnlocked.getRGB(x, y)),
                    )
                }
                if (original.green - maxOf(original.red, original.blue) < LILY_PAD_GREEN_DOMINANCE) {
                    continue
                }
                samples += LilyPadPixelEvidence(
                    x,
                    y,
                    original,
                    Rgb.fromArgb(locked.getRGB(x, y)),
                    Rgb.fromArgb(greenUnlocked.getRGB(x, y)),
                )
            }
        }
        println("ColorProgress lily-pad sampled RGBs: count=${samples.size}, examples=${samples.take(24)}")
        println("ColorProgress water sampled RGBs: count=${waterSamples.size}, examples=${waterSamples.take(12)}")

        val transitions = samples.filter { sample ->
            sample.locked.channelSpread <= GRAYSCALE_TOLERANCE &&
                sample.greenUnlocked.green - maxOf(sample.greenUnlocked.red, sample.greenUnlocked.blue) >=
                LILY_PAD_GREEN_DOMINANCE &&
                sample.greenUnlocked.green - sample.locked.green >= LILY_PAD_GREEN_GAIN
        }
        val waterLeaks = waterSamples.filter { sample ->
            sample.greenUnlocked.green - maxOf(sample.greenUnlocked.red, sample.greenUnlocked.blue) >=
                LILY_PAD_GREEN_DOMINANCE
        }
        check(samples.size >= REQUIRED_LILY_PAD_SAMPLES) {
            "Did not find enough shaders-off lily-pad pixels: ${samples.size}, first=${samples.take(24)}"
        }
        check(transitions.size >= REQUIRED_LILY_PAD_TRANSITIONS) {
            "Did not find enough lily-pad grayscale-to-green pixels: ${transitions.size}, " +
                "samples=${samples.take(24)}"
        }
        check(waterLeaks.isEmpty()) {
            "GREEN unlock restored sampled water pixels: count=${waterLeaks.size}, first=${waterLeaks.take(12)}"
        }
        return "sampled pixels=${samples.size}, matching transitions=${transitions.size}, " +
            "water samples=${waterSamples.size}, water leaks=${waterLeaks.size}, examples=${transitions.take(12)}"
    }

    private fun foliageEvidence(
        name: String,
        original: BufferedImage,
        locked: BufferedImage,
        green: BufferedImage,
        pink: BufferedImage,
    ): String? {
        val samples = mutableListOf<Rgb>()
        var desaturated = 0
        var restored = 0
        var leaks = 0
        for (y in original.height / 2 until original.height * 3 / 5) {
            for (x in original.width * 2 / 5 until original.width * 3 / 5) {
                val rgb = Rgb.fromArgb(original.getRGB(x, y))
                if (rgb.channelSpread < 30) continue
                // Exclude water and lily pads visible through transparent leaf texels.
                if (name == "cherry") {
                    if (rgb.red - rgb.green < 20 || rgb.blue - rgb.green < 20) continue
                } else if (rgb.green - maxOf(rgb.red, rgb.blue) < 10) {
                    continue
                }
                samples += rgb
                val before = Rgb.fromArgb(locked.getRGB(x, y))
                val after = Rgb.fromArgb((if (name == "cherry") pink else green).getRGB(x, y))
                val other = Rgb.fromArgb((if (name == "cherry") green else pink).getRGB(x, y))
                if (before.channelSpread <= GRAYSCALE_TOLERANCE) desaturated++
                if (before.channelSpread <= GRAYSCALE_TOLERANCE && rgb.maxChannelDifference(after) <= 8) restored++
                if (other.channelSpread > GRAYSCALE_TOLERANCE) leaks++
            }
        }
        val hues = samples.map { java.awt.Color.RGBtoHSB(it.red, it.green, it.blue, null)[0] * 360 }.sorted()
        println(
            "ColorProgress $name foliage evidence: samples=${samples.size}, gray=$desaturated, restored=$restored, leaks=$leaks, " +
                "hueRange=${hues.firstOrNull()}..${hues.lastOrNull()}, median=${hues.getOrNull(
                    hues.size / 2,
                )}, RGB=${samples.distinct().take(24)}",
        )
        return if (samples.size >= 24 && desaturated == samples.size && restored >= samples.size * 0.95 && leaks == 0) {
            null
        } else {
            "$name foliage: samples=${samples.size}, gray=$desaturated, restored=$restored, leaks=$leaks"
        }
    }

    private fun isolationEvidence(
        name: String,
        original: BufferedImage,
        locked: BufferedImage,
        own: BufferedImage,
        other: BufferedImage,
        sanity: BufferedImage,
    ): String? {
        val samples = mutableListOf<PixelEvidence>()
        var gray = 0
        var restored = 0
        var leaks = 0
        for (y in original.height / 2 until original.height * 3 / 5) {
            for (x in original.width * 2 / 5 until original.width * 3 / 5) {
                val rgb = Rgb.fromArgb(original.getRGB(x, y))
                if (name == "pale-oak") {
                    if (rgb.channelSpread > 12 || rgb.red !in 40..160) continue
                } else if (rgb.channelSpread < 30) {
                    continue
                }
                val before = Rgb.fromArgb(locked.getRGB(x, y))
                val after = Rgb.fromArgb(own.getRGB(x, y))
                samples += PixelEvidence(x, y, rgb, after)
                if (before.channelSpread <= 2) gray++
                if (name == "pale-oak") {
                    val baseline = Rgb.fromArgb(sanity.getRGB(x, y))
                    if (after.channelSpread <= baseline.channelSpread + 5) {
                        restored++
                    } else {
                        leaks++
                    }
                } else if (after.channelSpread >= rgb.channelSpread * 0.8) {
                    restored++
                }
                if (Rgb.fromArgb(other.getRGB(x, y)).channelSpread > 2) leaks++
            }
        }
        val evidence = "$name world isolation: samples=${samples.size}, gray=$gray, restored=$restored, leaks=$leaks, RGB=${samples.take(
            8,
        )}"
        println("ColorProgress $evidence")
        return if (samples.size >= 24 && gray == samples.size && restored >= samples.size * 0.95 && leaks == 0) null else evidence
    }

    private fun skyExemptionEvidence(original: BufferedImage, locked: BufferedImage): String? {
        val samples = mutableListOf<PixelEvidence>()
        for (y in 10 until original.height / 8 step 2) {
            for (x in original.width / 4 until original.width * 3 / 4 step 2) {
                val before = Rgb.fromArgb(original.getRGB(x, y))
                samples += PixelEvidence(x, y, before, Rgb.fromArgb(locked.getRGB(x, y)))
            }
        }
        val leaks = samples.filter { it.after.channelSpread > 2 }
        val evidence = "sky mask=0: samples=${samples.size}, leaks=${leaks.size}, examples=${samples.take(6)}"
        println("ColorProgress $evidence")
        return if (samples.count { it.before.channelSpread > 2 } >= 100 && leaks.isEmpty()) null else evidence
    }

    private fun leafExemptionEvidence(direct: BufferedImage, original: BufferedImage, locked: BufferedImage): String? {
        val leaves = mutableListOf<PixelEvidence>()
        val holes = mutableListOf<PixelEvidence>()
        for (y in ALTAR_REGION_TOP until ALTAR_REGION_BOTTOM) {
            for (x in ALTAR_LEAF_REGION_LEFT until ALTAR_REGION_RIGHT) {
                val altar = Rgb.fromArgb(direct.getRGB(x, y))
                // Restrict to non-green gem texels in the unobstructed reference: green now means covering leaves.
                if (altar.channelSpread < ALTAR_MIN_CHANNEL_SPREAD || altar.green - maxOf(altar.red, altar.blue) >= 10) continue
                val before = Rgb.fromArgb(original.getRGB(x, y))
                val after = Rgb.fromArgb(locked.getRGB(x, y))
                if (before.green - maxOf(before.red, before.blue) >= 10) {
                    leaves += PixelEvidence(x, y, before, after)
                } else if (before.maxChannelDifference(altar) <= 8 && before.channelSpread >= ALTAR_MIN_CHANNEL_SPREAD) {
                    holes += PixelEvidence(x, y, before, after)
                }
            }
        }
        val leaks = leaves.filter { it.after.channelSpread > 2 }
        val retainedHoles = holes.count {
            it.after.channelSpread >= ALTAR_MIN_CHANNEL_SPREAD && it.before.maxChannelDifference(it.after) <= ALTAR_MAX_COLOR_DIFFERENCE
        }
        val evidence = "leaves over altar mask=0: leaves=${leaves.size}, leaks=${leaks.size}, " +
            "holes=${holes.size}, retained=$retainedHoles, leafExamples=${leaves.take(6)}, holeExamples=${holes.take(6)}"
        println("ColorProgress $evidence")
        return if (leaves.size >= 24 && leaks.isEmpty() && holes.size >= 8 && retainedHoles == holes.size) null else evidence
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

    private fun buildAltarScene(setBlock: (BlockPos, net.minecraft.world.level.block.Block) -> Unit) {
        for (x in -10..10) {
            for (y in 60..75) {
                for (z in -10..10) {
                    setBlock(BlockPos(x, y, z), Blocks.AIR)
                }
            }
        }
        for (x in -6..6) {
            for (z in -1..7) {
                setBlock(BlockPos(x, 64, z), Blocks.CONCRETE.white())
            }
        }
        for (x in -3..-1) {
            for (z in 0..2) {
                setBlock(BlockPos(x, 65, z), ModBlocks.ALTAR)
            }
        }
        for (x in 1..3) {
            for (z in 0..2) {
                setBlock(BlockPos(x, 65, z), Blocks.WOOL.red())
            }
        }
    }

    private fun buildLilyPadPool(setBlock: (BlockPos, net.minecraft.world.level.block.Block) -> Unit) {
        for (x in -10..10) {
            for (y in 60..75) {
                for (z in -10..10) {
                    setBlock(BlockPos(x, y, z), Blocks.AIR)
                }
            }
        }
        for (x in -6..6) {
            for (z in -1..7) {
                setBlock(BlockPos(x, 63, z), Blocks.CONCRETE.white())
                setBlock(BlockPos(x, 64, z), Blocks.WATER)
                if (x in -4..4 && z in 0..6 && (x + z) % 2 == 0) {
                    setBlock(BlockPos(x, 65, z), Blocks.LILY_PAD)
                }
            }
        }
    }

    private data class LilyPadPixelEvidence(val x: Int, val y: Int, val original: Rgb, val locked: Rgb, val greenUnlocked: Rgb)

    private data class WaterPixelEvidence(val x: Int, val y: Int, val original: Rgb, val locked: Rgb, val greenUnlocked: Rgb)
}
