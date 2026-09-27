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
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelSample
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.math.abs

/**
 * Regression for GH#21/YKLB-130: with only RED unlocked, part of the pig's skin
 * was restored red. Pig skin texels must be PINK-owned and restore only under
 * the PINK mask, while the muted red / warm red skin controls in
 * [SkinColorClientGameTest] stay RED-owned.
 */
class PigSkinColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { singleplayer ->
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    server.commands.performPrefixedCommand(server.createCommandSourceStack(), "time set noon")
                    server.commands.performPrefixedCommand(server.createCommandSourceStack(), "gamerule minecraft:advance_time false")
                    val player = singleplayer.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, 0.5, 65.0, -4.0, emptySet(), 0.0F, 0.0F, false)
                    for (x in -6..6) {
                        for (z in -6..6) {
                            for (y in 64..75) {
                                level.setBlockAndUpdate(
                                    BlockPos(x, y, z),
                                    if (y == 64 || z == 4) Blocks.CONCRETE.white().defaultBlockState() else Blocks.AIR.defaultBlockState(),
                                )
                            }
                        }
                    }
                    val pig = checkNotNull(EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND))
                    pig.setNoAi(true)
                    pig.setPersistenceRequired()
                    pig.snapTo(0.5, 65.0, 0.5, 180.0F, 0.0F)
                    check(level.addFreshEntity(pig)) { "Failed to add the pig to the client game-test world" }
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
            context.input.lookAt(BlockPos(0, 65, 0))
            singleplayer.connection.waitForChunksRender()
            try {
                setIrisShadersEnabled(context, false)
                takeScreenshot(context, "pig-off")
                setShaderState(context, 65535)
                val baseline = readScreenshot(takeScreenshot(context, "pig-baseline"))
                val images = linkedMapOf<String, BufferedImage>()
                for ((name, mask) in listOf(
                    "locked" to 0,
                    "red" to (1 shl DyeColor.RED.ordinal),
                    "pink" to (1 shl DyeColor.PINK.ordinal),
                )) {
                    applyMask(context, mask)
                    images[name] = readScreenshot(takeScreenshot(context, "pig-$name"))
                }
                val samples = selectPigSamples(baseline)
                check(samples.size >= 20) { "Pig fixture missing skin pixels: ${samples.size}" }
                val failures = mutableListOf<String>()
                for ((name, image) in images) {
                    val restore = name == "pink"
                    val passed = samples.count { sample ->
                        val after = Rgb.fromArgb(image.getRGB(sample.x, sample.y))
                        if (restore) sample.color.maxChannelDifference(after) <= 12 else after.channelSpread <= 8
                    }
                    val example = samples[samples.size / 2]
                    val after = Rgb.fromArgb(image.getRGB(example.x, example.y))
                    val evidence = "mask=$name restore=$restore passed=$passed/${samples.size} " +
                        "xy=(${example.x},${example.y}) baseline=${example.color} after=$after"
                    println("ColorProgress pig skin evidence: $evidence")
                    if (passed < samples.size * 0.95) failures += evidence
                }
                check(failures.isEmpty()) { "Pig skin ownership failures:\n${failures.joinToString("\n")}" }
            } finally {
                applyMask(context, 0)
                context.runOnClient(FailableConsumer { it.options.fov().set(70) })
            }
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    // Sample uniform interior patches of the pig's warm red skin texels
    // (hue 0-8 deg, saturation 0.35-0.65) from the all-unlocked baseline.
    // Dark shadow texels such as (137,71,70) and (190,80,77) were RED-owned
    // before the PIG_PINK anchor fix, so each distinct color gets its own budget.
    private fun selectPigSamples(baseline: BufferedImage): List<PixelSample> {
        val samples = mutableListOf<PixelSample>()
        for (color in baselineColors(baseline)) {
            if (samples.size >= 60) break
            var added = 0
            for (y in baseline.height / 8 until baseline.height * 7 / 8) {
                if (added >= MAX_PER_COLOR) break
                for (x in baseline.width / 4 until baseline.width * 3 / 4) {
                    if (added >= MAX_PER_COLOR) break
                    val rgb = Rgb.fromArgb(baseline.getRGB(x, y))
                    if (rgb != color) continue
                    val hsv = Color.RGBtoHSB(rgb.red, rgb.green, rgb.blue, null)
                    val hue = hsv[0] * 360
                    val hueDistance = minOf(abs(hue - PIG_HUE), 360.0F - abs(hue - PIG_HUE))
                    if (hueDistance > 4.0 || abs(hsv[1] - PIG_SATURATION) > 0.15) continue
                    if (samples.any { abs(it.x - x) < 5 && abs(it.y - y) < 5 }) continue
                    if ((-4..4).all { dx -> (-4..4).all { dy -> baseline.getRGB(x + dx, y + dy) == rgb.toArgb() } }) {
                        samples += PixelSample(x, y, rgb)
                        added++
                    }
                }
            }
        }
        return samples
    }

    private fun baselineColors(baseline: BufferedImage): List<Rgb> {
        val counts = HashMap<Int, Int>()
        for (y in baseline.height / 4 until baseline.height * 3 / 4) {
            for (x in baseline.width / 3 until baseline.width * 2 / 3) {
                val rgb = Rgb.fromArgb(baseline.getRGB(x, y))
                if (rgb.channelSpread >= 30) counts[rgb.toArgb()] = (counts[rgb.toArgb()] ?: 0) + 1
            }
        }
        return counts.entries.sortedByDescending { it.value }.take(16).map { Rgb.fromArgb(it.key) }
    }

    private fun Rgb.toArgb(): Int = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

    companion object {
        // Measured from the warm temperate pig texel (230,121,115) restored red in the GH#21 report.
        private const val PIG_HUE = 2.5F
        private const val PIG_SATURATION = 0.50F
        private const val MAX_PER_COLOR = 6
    }
}
