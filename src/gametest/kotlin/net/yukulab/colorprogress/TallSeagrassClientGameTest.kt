package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.DoublePlantBlock
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import net.yukulab.colorprogress.support.ClientShaderTestSupport.withFrozenTicks
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

class TallSeagrassClientGameTest : FabricClientGameTest {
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
                    for (x in -6..6) {
                        for (z in -5..5) {
                            for (y in 64..70) level.setBlockAndUpdate(BlockPos(x, y, z), Blocks.AIR.defaultBlockState())
                            level.setBlockAndUpdate(BlockPos(x, 64, z), white)
                        }
                    }
                    for (x in -3..3) {
                        for (y in 65..68) {
                            for (z in 1..3) {
                                val state = when {
                                    y == 68 || z == 3 -> white
                                    x == -3 || x == 3 || z == 1 -> Blocks.GLASS.defaultBlockState()
                                    else -> Blocks.WATER.defaultBlockState()
                                }
                                level.setBlockAndUpdate(BlockPos(x, y, z), state)
                            }
                        }
                    }
                    level.setBlockAndUpdate(BlockPos(-1, 65, 2), Blocks.SEAGRASS.defaultBlockState())
                    level.setBlockAndUpdate(BlockPos(1, 65, 2), Blocks.TALL_SEAGRASS.defaultBlockState())
                    level.setBlockAndUpdate(
                        BlockPos(1, 66, 2),
                        Blocks.TALL_SEAGRASS.defaultBlockState().setValue(
                            DoublePlantBlock.HALF,
                            DoubleBlockHalf.UPPER,
                        ),
                    )
                    check(level.getBlockState(BlockPos(-1, 65, 2)).block == Blocks.SEAGRASS)
                    check(level.getBlockState(BlockPos(1, 65, 2)).block == Blocks.TALL_SEAGRASS)
                    check(level.getBlockState(BlockPos(1, 66, 2)).block == Blocks.TALL_SEAGRASS)
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, 0.5, 66.0, -3.5, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 66, 2))
            world.connection.waitForChunksRender()
            context.waitTicks(20)
            fun capture(label: String): BufferedImage {
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 66, 2))
                return readScreenshot(takeScreenshot(context, "issue16-tall-seagrass-$label"))
            }
            // The seagrass and water textures animate on the ticking atlas, which changes the plant silhouette and
            // water tint between captures. The five images are compared pixel by pixel, so freeze the tick (and with it
            // the atlas animation) to render every capture from the same animation frame.
            withFrozenTicks(context, { frozen -> world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(frozen) }) }) {
                setShaderState(context, 0, enableShaders = false)
                val baseline = capture("baseline")
                setShaderState(context, 0)
                val locked = capture("locked")
                applyMask(context, 1 shl DyeColor.BLUE.ordinal)
                val blue = capture("blue-unlocked")
                applyMask(context, 1 shl DyeColor.GREEN.ordinal)
                val green = capture("green-unlocked")
                applyMask(context, (1 shl DyeColor.BLUE.ordinal) or (1 shl DyeColor.GREEN.ordinal))
                val greenAndBlue = capture("green-blue-unlocked")
                evaluate(baseline, locked, blue, green, greenAndBlue)
                applyMask(context, 0)
            }
        }
        context.waitForScreen(TitleScreen::class.java)
    }
    private fun evaluate(
        baseline: BufferedImage,
        locked: BufferedImage,
        blue: BufferedImage,
        green: BufferedImage,
        greenAndBlue: BufferedImage,
    ) {
        check(listOf(locked, blue, green, greenAndBlue).all { it.width == baseline.width && it.height == baseline.height })
        val cx = baseline.width / 2
        val cy = baseline.height / 2
        // The fixed camera separates the tall plant halves at the horizontal glass bar.
        val regions = listOf(
            Region("tall_seagrass upper", cx - 152, cy - 20, cx - 92, cy + 100, 150),
            Region("tall_seagrass lower", cx - 152, cy + 112, cx - 92, cy + 185, 70),
            Region("seagrass", cx + 78, cy + 80, cx + 163, cy + 180, 70),
        )
        for (region in regions) {
            val transitions = mutableListOf<Pixel>()
            for (y in region.top until region.bottom step 2) {
                for (x in region.left until region.right step 2) {
                    val off = Rgb.fromArgb(baseline.getRGB(x, y))
                    val before = Rgb.fromArgb(locked.getRGB(x, y))
                    val blueOnly = Rgb.fromArgb(blue.getRGB(x, y))
                    val own = Rgb.fromArgb(greenAndBlue.getRGB(x, y))
                    if (own.green - blueOnly.green >= 5 && blueOnly.blue - own.blue >= 5 &&
                        own.green - own.red >= 25 && own.blue - own.green <= 15
                    ) {
                        transitions += Pixel(x, y, off, before, blueOnly, own)
                    }
                }
            }
            var greenOnly = 0
            for (y in region.top until region.bottom step 2) {
                for (x in region.left until region.right step 2) {
                    val before = Rgb.fromArgb(locked.getRGB(x, y))
                    val own = Rgb.fromArgb(green.getRGB(x, y))
                    if (before.channelSpread <= 8 && own.green - maxOf(own.red, own.blue) >= 10) greenOnly++
                }
            }
            val gray = transitions.count { it.locked.channelSpread <= 8 }
            val vanillaGreen = transitions.count { it.baseline.green - it.baseline.red >= 20 }
            println(
                "ColorProgress issue16 ${region.name}: transitions=${transitions.size}, gray=$gray, " +
                    "vanillaGreen=$vanillaGreen, greenOnly=$greenOnly, RGB=${transitions.take(3)}",
            )
            check(
                transitions.size >= region.minimum && greenOnly >= region.minimum &&
                    gray >= transitions.size * 9 / 10 && vanillaGreen >= transitions.size * 2 / 3,
            ) {
                "${region.name} must turn green with GREEN while water remains BLUE: " +
                    "transitions=${transitions.size}, greenOnly=$greenOnly, gray=$gray, vanillaGreen=$vanillaGreen"
            }
        }
    }

    private data class Region(val name: String, val left: Int, val top: Int, val right: Int, val bottom: Int, val minimum: Int)

    private data class Pixel(val x: Int, val y: Int, val baseline: Rgb, val locked: Rgb, val blue: Rgb, val greenAndBlue: Rgb)
}
