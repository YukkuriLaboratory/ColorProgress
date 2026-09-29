package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.data.worldgen.features.CaveFeatures
import net.minecraft.util.RandomSource
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluids
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import kotlin.math.abs

/** Runs the actual lush-cave feature so waterlogged states are chosen by vanilla world generation. */
class WorldgenDripleafClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { world ->
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(35)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            var target = BlockPos.ZERO
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    server.commands.performPrefixedCommand(server.createCommandSourceStack(), "time set noon")
                    server.commands.performPrefixedCommand(server.createCommandSourceStack(), "gamerule minecraft:advance_time false")
                    for (x in -16..16) {
                        for (z in -16..16) {
                            for (y in 60..64) level.setBlockAndUpdate(BlockPos(x, y, z), Blocks.STONE.defaultBlockState())
                            for (y in 65..76) level.setBlockAndUpdate(BlockPos(x, y, z), Blocks.AIR.defaultBlockState())
                        }
                    }
                    val feature = level.registryAccess().lookupOrThrow(Registries.FEATURE)
                        .getOrThrow(CaveFeatures.CLAY_POOL_WITH_DRIPLEAVES).value()
                    check(feature.place(level, level.chunkSource.generator, RandomSource.create(FEATURE_SEED), BlockPos(0, 65, 0)))
                    val generated = BlockPos.betweenClosed(-10, 64, -10, 10, 69, 10).map { it.immutable() }
                        .filter {
                            val block = level.getBlockState(it).block
                            block == Blocks.BIG_DRIPLEAF || block == Blocks.BIG_DRIPLEAF_STEM || block == Blocks.SMALL_DRIPLEAF
                        }
                    val states = generated.map { "$it=${level.getBlockState(it)}" }
                    println("ColorProgress issue43 worldgen seed=$FEATURE_SEED blocks=$states")
                    target = generated.lastOrNull {
                        level.getBlockState(it).block == Blocks.BIG_DRIPLEAF &&
                            level.getBlockState(it).getValue(BlockStateProperties.WATERLOGGED)
                    } ?: error("Fixed worldgen seed must produce a waterlogged big dripleaf leaf at pool height")
                    check(target.y == 64)
                    check(level.getFluidState(target).isSourceOfType(Fluids.WATER))
                    println(
                        "ColorProgress issue43 worldgen target=$target below=${level.getBlockState(target.below())} " +
                            "north=${level.getBlockState(target.north())} south=${level.getBlockState(target.south())} " +
                            "east=${level.getBlockState(target.east())} west=${level.getBlockState(target.west())}",
                    )
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, target.x + 3.5, target.y + 3.0, target.z - 2.5, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.input.lookAt(target)
            world.connection.waitForChunksRender()
            context.waitTicks(20)
            fun capture(label: String): BufferedImage {
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, target)
                return readScreenshot(takeScreenshot(context, "issue43-worldgen-dripleaf-$label"))
            }
            fun evaluateScene(name: String) {
                setShaderState(context, 0, enableShaders = false)
                val baseline = capture("$name-baseline")
                setShaderState(context, 0)
                val locked = capture("$name-locked")
                applyMask(context, 1 shl DyeColor.BLUE.ordinal)
                val blue = capture("$name-blue-unlocked")
                applyMask(context, (1 shl DyeColor.BLUE.ordinal) or (1 shl DyeColor.GREEN.ordinal))
                val both = capture("$name-blue-green-unlocked")
                evaluate(name, baseline, locked, blue, both)
            }
            evaluateScene("daylight")
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    // Recreate the reference's enclosed cave and white underwater light sources.
                    for (x in -16..16) {
                        for (z in -16..16) level.setBlockAndUpdate(BlockPos(x, 73, z), Blocks.STONE.defaultBlockState())
                        for (y in 65..72) {
                            level.setBlockAndUpdate(BlockPos(x, y, -16), Blocks.STONE.defaultBlockState())
                            level.setBlockAndUpdate(BlockPos(x, y, 16), Blocks.STONE.defaultBlockState())
                            level.setBlockAndUpdate(BlockPos(-16, y, x), Blocks.STONE.defaultBlockState())
                            level.setBlockAndUpdate(BlockPos(16, y, x), Blocks.STONE.defaultBlockState())
                        }
                    }
                    level.setBlockAndUpdate(target.offset(2, 0, 1), Blocks.SEA_LANTERN.defaultBlockState())
                    level.setBlockAndUpdate(target.offset(-2, 0, -1), Blocks.SEA_LANTERN.defaultBlockState())
                    check(level.getBlockState(target).block == Blocks.BIG_DRIPLEAF)
                    check(level.getFluidState(target).isSourceOfType(Fluids.WATER))
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            world.connection.waitForChunksRender()
            context.waitTicks(20)
            evaluateScene("cave")
            applyMask(context, 0)
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun evaluate(name: String, baseline: BufferedImage, locked: BufferedImage, blue: BufferedImage, both: BufferedImage) {
        check(listOf(locked, blue, both).all { it.width == baseline.width && it.height == baseline.height })
        val cx = baseline.width / 2
        val cy = baseline.height / 2
        val water = mutableListOf<Pixel>()
        val leaf = mutableListOf<Pixel>()
        for (y in cy - 120 until cy + 140 step 2) {
            for (x in cx - 180 until cx + 180 step 2) {
                val colors = listOf(baseline, locked, blue, both).map { Rgb.fromArgb(it.getRGB(x, y)) }
                val pixel = Pixel(x, y, colors[0], colors[1], colors[2], colors[3])
                if (pixel.baseline.blue - maxOf(pixel.baseline.red, pixel.baseline.green) >= 20) water += pixel
                if (
                    x in cx - 80..cx + 80 && y in cy - 90..cy + 20 &&
                    pixel.baseline.green - maxOf(pixel.baseline.red, pixel.baseline.blue) >= 10
                ) {
                    leaf += pixel
                }
            }
        }
        val waterLocked = water.count { it.locked.channelSpread <= 8 }
        val waterBlue = water.count { it.blue.blue - maxOf(it.blue.red, it.blue.green) >= 20 }
        val waterShape = water.count { abs(it.locked.red - luminance(it.baseline)) <= 8 }
        val waterBoth = water.count { it.both.maxChannelDifference(it.baseline) <= 16 }
        val leafLocked = leaf.count { it.locked.channelSpread <= 8 }
        val leafShape = leaf.count { abs(it.locked.red - luminance(it.baseline)) <= 5 }
        val leafBlueOnly = leaf.count { it.blue.channelSpread <= 8 }
        val leafBoth = leaf.count { it.both.maxChannelDifference(it.baseline) <= 16 }
        val leafRestored = leaf.count { it.both.green - maxOf(it.both.red, it.both.blue) >= 8 }
        println(
            "ColorProgress issue43 worldgen $name water=${water.size} locked=$waterLocked blue=$waterBlue " +
                "shape=$waterShape matchesVanilla=$waterBoth RGB=${water.take(3)}; leaf=${leaf.size} " +
                "locked=$leafLocked blueOnly=$leafBlueOnly shape=$leafShape restored=$leafRestored " +
                "matchesVanilla=$leafBoth RGB=${leaf.take(3)}",
        )
        check(
            water.size >= 100 && waterLocked >= water.size * 9 / 10 && waterBlue >= water.size * 9 / 10 &&
                waterShape >= water.size * 9 / 10 && waterBoth >= water.size * 4 / 5,
        ) { "World-generated waterlogged dripleaf must preserve vanilla water shape and restore water with BLUE" }
        check(
            leaf.size >= 50 && leafLocked >= leaf.size * 9 / 10 && leafBlueOnly >= leaf.size * 9 / 10 &&
                leafShape >= leaf.size * 9 / 10 && leafRestored >= leaf.size * 9 / 10 && leafBoth >= leaf.size * 4 / 5,
        ) { "World-generated waterlogged dripleaf must preserve vanilla leaf shape and restore its surface with GREEN" }
    }

    private fun luminance(rgb: Rgb): Double = 0.2126 * rgb.red + 0.7152 * rgb.green + 0.0722 * rgb.blue

    private data class Pixel(val x: Int, val y: Int, val baseline: Rgb, val locked: Rgb, val blue: Rgb, val both: Rgb)

    companion object {
        private const val FEATURE_SEED = 43L
    }
}
