package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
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

/** GH#42: farm animal coats must not inherit unrelated player-skin HSV anchors. */
class FarmAnimalVariantClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { singleplayer ->
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val source = server.createCommandSourceStack()
                    server.commands.performPrefixedCommand(source, "time set noon")
                    server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                    singleplayer.connection.serverPlayer.setGameMode(GameType.SPECTATOR)
                    for ((index, fixture) in FIXTURES.withIndex()) {
                        val origin = index * 16
                        for (x in origin - 6..origin + 6) {
                            for (z in -6..6) {
                                for (y in 64..75) {
                                    level.setBlockAndUpdate(
                                        BlockPos(x, y, z),
                                        if (y == 64 || z == 4) {
                                            Blocks.CONCRETE.white().defaultBlockState()
                                        } else {
                                            Blocks.AIR.defaultBlockState()
                                        },
                                    )
                                }
                            }
                        }
                        server.commands.performPrefixedCommand(
                            source,
                            "summon minecraft:${fixture.species} ${origin + 0.5} 65 0.5 " +
                                "{variant:\"minecraft:${fixture.variant}\",Age:${if (fixture.baby) -24000 else 0}," +
                                "NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[135f,0f]}",
                        )
                    }
                },
            )
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(35)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            val failures = mutableListOf<String>()
            try {
                for ((index, fixture) in FIXTURES.withIndex()) {
                    val origin = index * 16
                    singleplayer.server.runOnServer(
                        FailableConsumer { server ->
                            singleplayer.connection.serverPlayer.teleportTo(
                                server.overworld(),
                                origin + 0.5,
                                65.0,
                                if (fixture.baby) -2.5 else -4.0,
                                emptySet(),
                                0.0F,
                                0.0F,
                                false,
                            )
                        },
                    )
                    context.waitTick()
                    singleplayer.connection.waitForClientboundPackets()
                    context.input.lookAt(BlockPos(origin, 65, 0))
                    singleplayer.connection.waitForChunksRender()
                    val prefix = "farm-${fixture.species}-${fixture.variant}${if (fixture.baby) "-baby" else ""}"
                    setIrisShadersEnabled(context, false)
                    takeScreenshot(context, "$prefix-off")
                    setShaderState(context, 65535)
                    val baseline = readScreenshot(takeScreenshot(context, "$prefix-baseline"))
                    val samples = selectCoatSamples(baseline, fixture)
                    val minimumSamples = if (fixture.variant == "cold" && fixture.species == "pig") 16 else 30
                    check(samples.size >= minimumSamples) { "$prefix fixture missing coat pixels: ${samples.size}" }
                    for ((name, mask) in MASKS) {
                        applyMask(context, mask)
                        val image = readScreenshot(takeScreenshot(context, "$prefix-$name"))
                        val restore = if (fixture.species == "pig" && fixture.variant == "warm") name == "pink" else name == "brown-orange"
                        val passed = samples.count { sample ->
                            val after = Rgb.fromArgb(image.getRGB(sample.x, sample.y))
                            if (restore) sample.color.maxChannelDifference(after) <= 12 else after.channelSpread <= 8
                        }
                        val example = samples.firstOrNull { sample ->
                            val after = Rgb.fromArgb(image.getRGB(sample.x, sample.y))
                            if (restore) sample.color.maxChannelDifference(after) > 12 else after.channelSpread > 8
                        } ?: samples[samples.size / 2]
                        val after = Rgb.fromArgb(image.getRGB(example.x, example.y))
                        val evidence = "$prefix mask=$name restore=$restore passed=$passed/${samples.size} " +
                            "xy=(${example.x},${example.y}) baseline=${example.color} after=$after"
                        println("ColorProgress farm variant evidence: $evidence")
                        if (passed < samples.size * 0.95) failures += evidence
                    }
                }
                check(failures.isEmpty()) { "Farm variant ownership failures:\n${failures.joinToString("\n")}" }
            } finally {
                applyMask(context, 0)
                context.runOnClient(FailableConsumer { it.options.fov().set(70) })
            }
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun selectCoatSamples(baseline: BufferedImage, fixture: Fixture): List<PixelSample> {
        val counts = mutableMapOf<Int, Int>()
        for (y in baseline.height / 8 until baseline.height * 7 / 8) {
            for (x in baseline.width / 4 until baseline.width * 3 / 4) {
                val argb = baseline.getRGB(x, y)
                val rgb = Rgb.fromArgb(argb)
                val hsv = Color.RGBtoHSB(rgb.red, rgb.green, rgb.blue, null)
                val hue = hsv[0] * 360
                // Cow muzzles/udders stay independently pink. Pig samples include its red-brown legs.
                val coat = if (fixture.species == "pig" && fixture.variant == "cold") {
                    // Cold pig tan fur is a control: its existing ORANGE ownership stays intact.
                    hue in 17f..28f && hsv[1] in 0.35f..0.46f
                } else {
                    hue in (if (fixture.species == "pig") 0f else 9f)..40f && hsv[1] >= 0.28f
                }
                if (rgb.channelSpread >= 30 && coat) {
                    counts[argb] = (counts[argb] ?: 0) + 1
                }
            }
        }
        val samples = mutableListOf<PixelSample>()
        for ((argb, _) in counts.entries.sortedByDescending { it.value }.take(20)) {
            var count = 0
            for (y in baseline.height / 8 until baseline.height * 7 / 8) {
                for (x in baseline.width / 4 until baseline.width * 3 / 4) {
                    if (count >= 8 || baseline.getRGB(x, y) != argb) continue
                    if (samples.any { abs(it.x - x) < 6 && abs(it.y - y) < 6 }) continue
                    if ((-3..3).all { dx -> (-3..3).all { dy -> baseline.getRGB(x + dx, y + dy) == argb } }) {
                        samples += PixelSample(x, y, Rgb.fromArgb(argb))
                        count++
                    }
                }
            }
        }
        return samples
    }

    private data class Fixture(val species: String, val variant: String, val baby: Boolean = false)

    companion object {
        private val FIXTURES = listOf(
            Fixture("cow", "cold"),
            Fixture("cow", "warm"),
            Fixture("pig", "warm"),
            Fixture("cow", "cold", baby = true),
            Fixture("cow", "warm", baby = true),
            Fixture("pig", "warm", baby = true),
            Fixture("pig", "cold"),
        )
        private val MASKS = listOf(
            "locked" to 0,
            "red" to (1 shl DyeColor.RED.ordinal),
            "pink" to (1 shl DyeColor.PINK.ordinal),
            "brown-orange" to ((1 shl DyeColor.BROWN.ordinal) or (1 shl DyeColor.ORANGE.ordinal)),
        )
    }
}
