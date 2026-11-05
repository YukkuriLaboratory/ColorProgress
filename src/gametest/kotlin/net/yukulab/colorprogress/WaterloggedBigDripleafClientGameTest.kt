package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.DoublePlantBlock
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf
import net.minecraft.world.level.material.Fluids
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import net.yukulab.colorprogress.support.ClientShaderTestSupport.withFrozenTicks
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

class WaterloggedBigDripleafClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { world ->
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(35)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    server.commands.performPrefixedCommand(server.createCommandSourceStack(), "time set noon")
                    server.commands.performPrefixedCommand(server.createCommandSourceStack(), "gamerule minecraft:advance_time false")
                    val white = Blocks.CONCRETE.white().defaultBlockState()
                    for (x in -5..5) {
                        for (z in -2..6) {
                            level.setBlockAndUpdate(BlockPos(x, 63, z), white)
                            for (y in 64..69) level.setBlockAndUpdate(BlockPos(x, y, z), Blocks.AIR.defaultBlockState())
                        }
                    }
                    for (x in -2..2) {
                        for (z in 1..5) {
                            level.setBlockAndUpdate(BlockPos(x, 64, z), Blocks.WATER.defaultBlockState())
                        }
                    }
                    val pos = BlockPos(0, 64, 3)
                    // Vanilla leaf top (15/16) sits above the source-water surface (8/9).
                    val leaf = Blocks.BIG_DRIPLEAF.defaultBlockState()
                        .setValue(BlockStateProperties.WATERLOGGED, true)
                    level.setBlockAndUpdate(pos, leaf)
                    check(level.getBlockState(pos).getValue(BlockStateProperties.WATERLOGGED))
                    check(level.getFluidState(pos).isSourceOfType(Fluids.WATER))
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, 0.5, 68.0, -1.5, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 64, 3))
            world.connection.waitForChunksRender()
            context.waitTicks(20)
            fun capture(label: String): BufferedImage {
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 64, 3))
                return readScreenshot(takeScreenshot(context, "issue17-waterlogged-big-dripleaf-$label"))
            }

            // Water animates on the ticking atlas; freeze ticks around each baseline/locked/unlocked capture group so
            // the four images are compared from one animation frame. Server-side edits happen while unfrozen.
            fun <T> frozen(block: () -> T): T = withFrozenTicks(
                context,
                { value -> world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(value) }) },
                block,
            )
            val (baseline, locked, blue, blueAndGreen) = frozen {
                setShaderState(context, 0, enableShaders = false)
                val baseline = capture("baseline")
                setShaderState(context, 0)
                val locked = capture("locked")
                applyMask(context, 1 shl DyeColor.BLUE.ordinal)
                val blue = capture("blue-unlocked")
                applyMask(context, (1 shl DyeColor.BLUE.ordinal) or (1 shl DyeColor.GREEN.ordinal))
                val blueAndGreen = capture("blue-green-unlocked")
                listOf(baseline, locked, blue, blueAndGreen)
            }
            evaluate(baseline, locked, blue, blueAndGreen)
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    for (x in -2..2) {
                        for (z in 1..5) {
                            level.setBlockAndUpdate(BlockPos(x, 65, z), Blocks.WATER.defaultBlockState())
                        }
                    }
                    check(level.getBlockState(BlockPos(0, 64, 3)).block == Blocks.BIG_DRIPLEAF)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            world.connection.waitForChunksRender()
            context.waitTicks(20)
            val (submergedBaseline, submergedLocked, submergedBlue, submergedBoth) = frozen {
                setShaderState(context, 0, enableShaders = false)
                val submergedBaseline = capture("submerged-baseline")
                setShaderState(context, 0)
                val submergedLocked = capture("submerged-locked")
                applyMask(context, 1 shl DyeColor.BLUE.ordinal)
                val submergedBlue = capture("submerged-blue-unlocked")
                applyMask(context, (1 shl DyeColor.BLUE.ordinal) or (1 shl DyeColor.GREEN.ordinal))
                val submergedBoth = capture("submerged-blue-green-unlocked")
                listOf(submergedBaseline, submergedLocked, submergedBlue, submergedBoth)
            }
            evaluateSubmerged(baseline, submergedBaseline, submergedLocked, submergedBlue, submergedBoth)
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    // The preceding submerged case spills water into adjacent air.
                    // Rebuild a bounded one-block-deep pool before modelling natural growth.
                    val white = Blocks.CONCRETE.white().defaultBlockState()
                    for (x in -5..5) {
                        for (z in -2..6) {
                            level.setBlockAndUpdate(BlockPos(x, 64, z), white)
                            for (y in 65..69) level.setBlockAndUpdate(BlockPos(x, y, z), Blocks.AIR.defaultBlockState())
                        }
                    }
                    for (x in -2..2) {
                        for (z in 1..5) {
                            level.setBlockAndUpdate(BlockPos(x, 64, z), Blocks.WATER.defaultBlockState())
                        }
                    }
                    val stemPos = BlockPos(0, 64, 3)
                    val leafPos = stemPos.above()
                    level.setBlockAndUpdate(stemPos.below(), Blocks.CLAY.defaultBlockState())
                    level.setBlockAndUpdate(
                        stemPos,
                        Blocks.BIG_DRIPLEAF_STEM.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true),
                    )
                    level.setBlockAndUpdate(leafPos, Blocks.BIG_DRIPLEAF.defaultBlockState())
                    check(level.getBlockState(stemPos).block == Blocks.BIG_DRIPLEAF_STEM)
                    check(level.getFluidState(stemPos).isSourceOfType(Fluids.WATER))
                    check(level.getBlockState(leafPos).block == Blocks.BIG_DRIPLEAF)
                    check(!level.getBlockState(leafPos).getValue(BlockStateProperties.WATERLOGGED))
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 65, 3))
            world.connection.waitForChunksRender()
            context.waitTicks(20)
            val (naturalBaseline, naturalLocked, naturalBlue, naturalBoth) = frozen {
                setShaderState(context, 0, enableShaders = false)
                val naturalBaseline = capture("natural-baseline")
                setShaderState(context, 0)
                val naturalLocked = capture("natural-locked")
                applyMask(context, 1 shl DyeColor.BLUE.ordinal)
                val naturalBlue = capture("natural-blue-unlocked")
                applyMask(context, (1 shl DyeColor.BLUE.ordinal) or (1 shl DyeColor.GREEN.ordinal))
                val naturalBoth = capture("natural-blue-green-unlocked")
                listOf(naturalBaseline, naturalLocked, naturalBlue, naturalBoth)
            }
            evaluateNatural("big", naturalBaseline, naturalLocked, naturalBlue, naturalBoth)
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val lowerPos = BlockPos(0, 64, 3)
                    val upperPos = lowerPos.above()
                    level.setBlockAndUpdate(upperPos, Blocks.AIR.defaultBlockState())
                    level.setBlockAndUpdate(lowerPos, Blocks.WATER.defaultBlockState())
                    level.setBlockAndUpdate(
                        lowerPos,
                        Blocks.SMALL_DRIPLEAF.defaultBlockState()
                            .setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER)
                            .setValue(BlockStateProperties.WATERLOGGED, true),
                    )
                    level.setBlockAndUpdate(
                        upperPos,
                        Blocks.SMALL_DRIPLEAF.defaultBlockState()
                            .setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER)
                            .setValue(BlockStateProperties.WATERLOGGED, false),
                    )
                    check(level.getBlockState(lowerPos).block == Blocks.SMALL_DRIPLEAF)
                    check(level.getFluidState(lowerPos).isSourceOfType(Fluids.WATER))
                    check(level.getBlockState(upperPos).block == Blocks.SMALL_DRIPLEAF)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            world.connection.waitForChunksRender()
            context.waitTicks(20)
            val (smallBaseline, smallLocked, smallBlue, smallBoth) = frozen {
                setShaderState(context, 0, enableShaders = false)
                val smallBaseline = capture("natural-small-baseline")
                setShaderState(context, 0)
                val smallLocked = capture("natural-small-locked")
                applyMask(context, 1 shl DyeColor.BLUE.ordinal)
                val smallBlue = capture("natural-small-blue-unlocked")
                applyMask(context, (1 shl DyeColor.BLUE.ordinal) or (1 shl DyeColor.GREEN.ordinal))
                val smallBoth = capture("natural-small-blue-green-unlocked")
                listOf(smallBaseline, smallLocked, smallBlue, smallBoth)
            }
            evaluateNatural("small", smallBaseline, smallLocked, smallBlue, smallBoth)
            applyMask(context, 0)
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun evaluate(baseline: BufferedImage, locked: BufferedImage, blue: BufferedImage, blueAndGreen: BufferedImage) {
        check(listOf(locked, blue, blueAndGreen).all { it.width == baseline.width && it.height == baseline.height })
        val cx = baseline.width / 2
        val cy = baseline.height / 2
        val water = mutableListOf<Pixel>()
        val leaf = mutableListOf<Pixel>()
        for (y in cy + 30 until cy + 120 step 4) {
            for (x in cx - 130 until cx + 130 step 4) {
                val pixel = pixel(x, y, baseline, locked, blue, blueAndGreen)
                if (pixel.baseline.blue - maxOf(pixel.baseline.red, pixel.baseline.green) >= 20) water += pixel
            }
        }
        for (y in cy - 65 until cy + 15 step 2) {
            for (x in cx - 55 until cx + 55 step 2) {
                val pixel = pixel(x, y, baseline, locked, blue, blueAndGreen)
                if (pixel.baseline.green - maxOf(pixel.baseline.red, pixel.baseline.blue) >= 20) leaf += pixel
            }
        }
        val waterLocked = water.count { it.locked.channelSpread <= 8 }
        val waterBlue = water.count { it.blue.blue - maxOf(it.blue.red, it.blue.green) >= 20 }
        val waterBoth = water.count { it.blueAndGreen.blue - maxOf(it.blueAndGreen.red, it.blueAndGreen.green) >= 20 }
        val leafLocked = leaf.count { it.locked.channelSpread <= 8 }
        val leafBlueOnly = leaf.count { it.blue.channelSpread <= 8 }
        val leafBoth = leaf.count { it.blueAndGreen.green - maxOf(it.blueAndGreen.red, it.blueAndGreen.blue) >= 20 }
        val waterExamples = water.take(3)
        val leafExamples = leaf.take(3)
        println(
            "ColorProgress issue17 water samples=${water.size} locked=$waterLocked blue=$waterBlue both=$waterBoth " +
                "RGB=$waterExamples; leaf samples=${leaf.size} locked=$leafLocked " +
                "blueOnly=$leafBlueOnly both=$leafBoth RGB=$leafExamples",
        )
        check(
            water.size >= 100 && waterLocked >= water.size * 9 / 10 && waterBlue >= water.size * 9 / 10 && waterBoth >= water.size * 9 / 10,
        ) {
            "Water around the waterlogged leaf must match vanilla visibility and unlock with BLUE"
        }
        check(leaf.size >= 50 && leafLocked >= leaf.size * 9 / 10 && leafBlueOnly >= leaf.size * 9 / 10 && leafBoth >= leaf.size * 9 / 10) {
            "The leaf surface must remain visible above the water and unlock with GREEN"
        }
    }

    private fun evaluateSubmerged(
        shallowBaseline: BufferedImage,
        baseline: BufferedImage,
        locked: BufferedImage,
        blue: BufferedImage,
        blueAndGreen: BufferedImage,
    ) {
        check(listOf(shallowBaseline, locked, blue, blueAndGreen).all { it.width == baseline.width && it.height == baseline.height })
        val cx = baseline.width / 2
        val cy = baseline.height / 2
        val overLeaf = mutableListOf<Pixel>()
        for (y in cy - 60 until cy + 15 step 2) {
            for (x in cx - 47 until cx + 48 step 2) {
                val shallow = Rgb.fromArgb(shallowBaseline.getRGB(x, y))
                if (shallow.green - maxOf(shallow.red, shallow.blue) < 20) continue
                overLeaf += pixel(x, y, baseline, locked, blue, blueAndGreen)
            }
        }
        val vanillaWater = overLeaf.count { it.baseline.blue - it.baseline.green >= 10 }
        val gray = overLeaf.count { it.locked.channelSpread <= 8 }
        val blueWater = overLeaf.count { it.blue.blue - it.blue.green >= 20 }
        val leafRestored = overLeaf.count { it.blue.blue - it.blueAndGreen.blue >= 5 }
        val matchesVanilla = overLeaf.count { it.blueAndGreen.maxChannelDifference(it.baseline) <= 16 }
        println(
            "ColorProgress issue17 submerged leaf samples=${overLeaf.size}, vanillaWater=$vanillaWater, " +
                "gray=$gray, blueWater=$blueWater, leafRestored=$leafRestored, matchesVanilla=$matchesVanilla, " +
                "RGB=${overLeaf.take(3)}",
        )
        check(
            overLeaf.size >= 100 && vanillaWater >= overLeaf.size * 9 / 10 && gray >= overLeaf.size * 9 / 10 &&
                blueWater >= overLeaf.size * 9 / 10 && leafRestored >= overLeaf.size * 9 / 10 &&
                matchesVanilla >= overLeaf.size * 4 / 5,
        ) { "Submerged waterlogged dripleaf must show vanilla water over the leaf and restore both BLUE and GREEN" }
    }

    private fun evaluateNatural(
        name: String,
        baseline: BufferedImage,
        locked: BufferedImage,
        blue: BufferedImage,
        blueAndGreen: BufferedImage,
    ) {
        check(listOf(locked, blue, blueAndGreen).all { it.width == baseline.width && it.height == baseline.height })
        val cx = baseline.width / 2
        val cy = baseline.height / 2
        val water = mutableListOf<Pixel>()
        val leaf = mutableListOf<Pixel>()
        for (y in cy - 110 until cy + 130 step 3) {
            for (x in cx - 140 until cx + 140 step 3) {
                val sample = pixel(x, y, baseline, locked, blue, blueAndGreen)
                if (sample.baseline.blue - maxOf(sample.baseline.red, sample.baseline.green) >= 20) water += sample
                if (sample.baseline.green - maxOf(sample.baseline.red, sample.baseline.blue) >= 20) leaf += sample
            }
        }
        val waterLocked = water.count { it.locked.channelSpread <= 8 }
        val waterBlue = water.count { it.blue.blue - maxOf(it.blue.red, it.blue.green) >= 20 }
        val waterBoth = water.count { it.blueAndGreen.maxChannelDifference(it.baseline) <= 16 }
        val waterShape = water.count { kotlin.math.abs(it.locked.red - luminance(it.baseline)) <= 8 }
        val leafLocked = leaf.count { it.locked.channelSpread <= 8 }
        val leafShape = leaf.count { kotlin.math.abs(it.locked.red - luminance(it.baseline)) <= 5 }
        val leafBlueOnly = leaf.count { it.blue.channelSpread <= 8 }
        val leafBoth = leaf.count { it.blueAndGreen.green - maxOf(it.blueAndGreen.red, it.blueAndGreen.blue) >= 20 }
        val leafMatchesVanilla = leaf.count { it.blueAndGreen.maxChannelDifference(it.baseline) <= 16 }
        println(
            "ColorProgress issue43 natural $name dripleaf water=${water.size} locked=$waterLocked blue=$waterBlue " +
                "matchesVanilla=$waterBoth shape=$waterShape RGB=${water.take(3)}; leaf=${leaf.size} locked=$leafLocked " +
                "shape=$leafShape blueOnly=$leafBlueOnly both=$leafBoth matchesVanilla=$leafMatchesVanilla RGB=${leaf.take(3)}",
        )
        check(
            water.size >= 100 && waterLocked >= water.size * 9 / 10 && waterBlue >= water.size * 9 / 10 &&
                waterBoth >= water.size * 4 / 5 && waterShape >= water.size * 9 / 10,
        ) { "Water surrounding a naturally shaped dripleaf stem must remain visible and unlock with BLUE" }
        check(
            leaf.size >= 50 && leafLocked >= leaf.size * 9 / 10 && leafShape >= leaf.size * 9 / 10 &&
                leafBlueOnly >= leaf.size * 9 / 10 &&
                leafBoth >= leaf.size * 9 / 10 && leafMatchesVanilla >= leaf.size * 4 / 5,
        ) { "Naturally shaped dripleaf foliage must match vanilla visibility and unlock with GREEN" }
    }

    private fun luminance(rgb: Rgb): Double = 0.2126 * rgb.red + 0.7152 * rgb.green + 0.0722 * rgb.blue

    private fun pixel(x: Int, y: Int, vararg images: BufferedImage): Pixel {
        val colors = images.map { Rgb.fromArgb(it.getRGB(x, y)) }
        return Pixel(x, y, colors[0], colors[1], colors[2], colors[3])
    }

    private data class Pixel(val x: Int, val y: Int, val baseline: Rgb, val locked: Rgb, val blue: Rgb, val blueAndGreen: Rgb)
}
