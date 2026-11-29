package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ParticleStatus
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.GRAYSCALE_TOLERANCE
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The starfield of an end portal / end gateway is assigned BLACK, so it must follow the BLACK unlock bit alone and,
 * once unlocked, look like the vanilla starfield: the same colors, the same number of layers (15 for the portal, 16
 * for the gateway) and the same scale. Locked, it is the gray of that same starfield.
 *
 * The thresholds below were fixed before the first run against the unfixed pack and are not tuned afterwards except
 * for the measured spread between two vanilla (shaders off) captures. The vanilla animation is driven by the game
 * time and the pack's by the wall clock, so frames never align; the metrics are means over [FRAMES] frames
 * [FRAME_INTERVAL_TICKS] ticks apart instead. Locked, the surface must have a channel spread of exactly 0 and keep
 * the contrast of the star pattern (a uniform gray would pass the spread check alone).
 */
class EndPortalColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        for ((label, block) in listOf("end-portal" to Blocks.END_PORTAL, "end-gateway" to Blocks.END_GATEWAY)) {
            runCase(context, label, block, failures)
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    private fun runCase(context: ClientGameTestContext, label: String, portal: Block, failures: MutableList<String>) {
        val gateway = portal == Blocks.END_GATEWAY
        val portalY = if (gateway) 125 else 123
        var particles: ParticleStatus? = null
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    // Gateways shoot a beam upwards, so they are viewed from below where the beam stays behind the face.
                    val eyeY = if (gateway) 121.0 else 126.5
                    player.teleportTo(level, 0.5, eyeY, 0.5, emptySet(), 0.0F, if (gateway) -90.0F else 90.0F, false)
                    for (x in -6..6) {
                        for (y in 120..135) {
                            for (z in -6..6) {
                                val shell = x == -6 || x == 6 || y == 120 || y == 135 || z == 6 || z == -6
                                val block = when {
                                    shell -> Blocks.CONCRETE.gray()
                                    y == portalY && x in -2..2 && z in -2..2 -> portal
                                    else -> Blocks.AIR
                                }
                                level.setBlock(BlockPos(x, y, z), block.defaultBlockState(), 2)
                            }
                        }
                    }
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(70)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                    particles = client.options.particles().get()
                    // The portal's smoke particles would add to the colors being compared.
                    client.options.particles().set(ParticleStatus.MINIMAL)
                },
            )
            context.input.lookAt(BlockPos(0, portalY, 0))
            world.connection.waitForChunksRender()
            // A gateway shoots its beam for its first 200 ticks and again for 40 ticks every 2400 ticks. Every batch of
            // frames therefore starts with all 25 gateways of the fixture freshly placed in the same tick and finished
            // with their first beam.
            fun settleGateway() {
                if (!gateway) return
                world.server.runOnServer(
                    FailableConsumer { server ->
                        val level = server.overworld()
                        for (x in -2..2) {
                            for (z in -2..2) level.setBlock(BlockPos(x, portalY, z), Blocks.AIR.defaultBlockState(), 2)
                        }
                        for (x in -2..2) {
                            for (z in -2..2) level.setBlock(BlockPos(x, portalY, z), portal.defaultBlockState(), 2)
                        }
                    },
                )
                context.waitTick()
                world.connection.waitForClientboundPackets()
                context.waitTicks(GATEWAY_BEAM_TICKS + 20)
            }
            try {
                setIrisShadersEnabled(context, false)
                world.connection.waitForChunksRender(false)
                settleGateway()
                val baseline = capture(context, "$label-baseline")
                val baselineRepeat = capture(context, "$label-baseline-repeat")
                setIrisShadersEnabled(context, true)
                val all = 0xFFFF
                val black = 1 shl DyeColor.BLACK.ordinal
                val magenta = 1 shl DyeColor.MAGENTA.ordinal
                val cases = listOf(
                    Case("locked", 0, expectColor = false),
                    Case("black_only", black, expectColor = true),
                    Case("magenta_only", magenta, expectColor = false),
                    Case("all_but_black", all and black.inv(), expectColor = false),
                    Case("all_but_magenta", all and magenta.inv(), expectColor = true),
                    Case("all", all, expectColor = true),
                )
                val stats = cases.associateWith { case ->
                    applyMask(context, case.mask)
                    world.connection.waitForChunksRender(false)
                    settleGateway()
                    capture(context, "$label-${case.name}")
                }
                verify(label, gateway, baseline, baselineRepeat, stats, failures)
            } finally {
                applyMask(context, 0)
                particles?.let { saved -> context.runOnClient(FailableConsumer { it.options.particles().set(saved) }) }
            }
        }
    }

    /** Captures [FRAMES] frames, kept as `build/<name>.png` (the first) and `build/<name>-f<n>.png`. */
    private fun capture(context: ClientGameTestContext, name: String): Stats {
        val frames = (0 until FRAMES).map { index ->
            if (index > 0) context.waitTicks(FRAME_INTERVAL_TICKS)
            Stats.of(readScreenshot(takeScreenshot(context, if (index == 0) name else "$name-f$index")))
                .also { println("ColorProgress $name frame $index: $it") }
        }
        return Stats.mean(frames)
    }

    private data class Case(val name: String, val mask: Int, val expectColor: Boolean)

    /** Metrics over one fixed central region (x +-160, y +-96 px); colors and stars every 2px, transitions per row. */
    private data class Stats(
        val red: Double,
        val green: Double,
        val blue: Double,
        val spread: Double,
        val spreadShare: Double,
        val coloredShare: Double,
        val luminance: Double,
        val blueStarShare: Double,
        val transitions: Double,
        val maxSpread: Int,
        val luminanceDeviation: Double,
    ) {
        override fun toString(): String {
            val format = "RGB=(%.1f,%.1f,%.1f) spread=%.2f spread>8=%.4f spread>12=%.4f lum=%.2f blueStar=%.5f " +
                "transitions/row=%.2f maxSpread=%d lumStd=%.2f"
            return format.format(
                red, green, blue, spread, spreadShare, coloredShare, luminance, blueStarShare, transitions, maxSpread,
                luminanceDeviation,
            )
        }

        companion object {
            fun of(image: BufferedImage): Stats {
                val cx = image.width / 2
                val cy = image.height / 2
                var count = 0
                var red = 0.0
                var green = 0.0
                var blue = 0.0
                var spread = 0.0
                var spread8 = 0
                var spread12 = 0
                var luminance = 0.0
                var luminanceSquares = 0.0
                var maxSpread = 0
                var stars = 0
                for (y in cy - 96..cy + 96 step 2) {
                    for (x in cx - 160..cx + 160 step 2) {
                        val rgb = Rgb.fromArgb(image.getRGB(x, y))
                        count++
                        red += rgb.red
                        green += rgb.green
                        blue += rgb.blue
                        spread += rgb.channelSpread
                        if (rgb.channelSpread > 8) spread8++
                        if (rgb.channelSpread > GRAYSCALE_TOLERANCE) spread12++
                        val lum = 0.2126 * rgb.red + 0.7152 * rgb.green + 0.0722 * rgb.blue
                        luminance += lum
                        luminanceSquares += lum * lum
                        maxSpread = maxOf(maxSpread, rgb.channelSpread)
                        if (rgb.blue >= 90 && rgb.blue - rgb.green >= 40) stars++
                    }
                }
                var rows = 0
                var changes = 0
                for (y in cy - 96..cy + 96 step 2) {
                    rows++
                    var previous = false
                    for (x in cx - 160..cx + 160) {
                        val rgb = Rgb.fromArgb(image.getRGB(x, y))
                        val bright = maxOf(rgb.red, rgb.green, rgb.blue) > 60
                        if (x > cx - 160 && bright != previous) changes++
                        previous = bright
                    }
                }
                return Stats(
                    red / count, green / count, blue / count, spread / count, spread8.toDouble() / count,
                    spread12.toDouble() / count, luminance / count, stars.toDouble() / count, changes.toDouble() / rows,
                    maxSpread, sqrt(maxOf(0.0, luminanceSquares / count - (luminance / count) * (luminance / count))),
                )
            }

            fun mean(all: List<Stats>) = Stats(
                all.map { it.red }.average(), all.map { it.green }.average(), all.map { it.blue }.average(),
                all.map { it.spread }.average(), all.map { it.spreadShare }.average(), all.map { it.coloredShare }.average(),
                all.map { it.luminance }.average(), all.map { it.blueStarShare }.average(), all.map { it.transitions }.average(),
                all.maxOf { it.maxSpread }, all.map { it.luminanceDeviation }.average(),
            )
        }
    }

    private fun verify(
        label: String,
        gateway: Boolean,
        baseline: Stats,
        baselineRepeat: Stats,
        stats: Map<Case, Stats>,
        failures: MutableList<String>,
    ) {
        println("ColorProgress $label evidence: baseline $baseline")
        println("ColorProgress $label evidence: baseline-repeat $baselineRepeat")
        println(
            "ColorProgress $label evidence: baseline lumStd spread: %.2f vs %.2f".format(
                baseline.luminanceDeviation,
                baselineRepeat.luminanceDeviation,
            ),
        )
        fun fail(message: String) {
            failures += "$label $message"
        }

        fun within(name: String, actual: Double, expected: Double, relative: Double, absolute: Double? = null, tag: String) {
            val delta = abs(actual - expected)
            if (delta > expected * relative || (absolute != null && delta > absolute)) {
                fail("$tag $name=%.3f differs from vanilla %.3f".format(actual, expected))
            }
        }

        // Sanity: the vanilla capture itself must be the expected layer count, or the fixture is wrong.
        fun layersOk(share: Double) = if (gateway) share in GATEWAY_BLUE_STAR_RANGE else share <= PORTAL_BLUE_STAR_MAX
        if (!layersOk(
                baseline.blueStarShare,
            )
        ) {
            fail("vanilla baseline blueStar=%.5f is not a ${if (gateway) 16 else 15}-layer starfield".format(baseline.blueStarShare))
        }

        val blackOnly = stats.entries.first { it.key.name == "black_only" }.value
        for ((case, s) in stats) {
            println("ColorProgress $label evidence: mask=${case.name}(${case.mask}) $s")
            if (case.expectColor) {
                within("meanR", s.red, baseline.red, COLOR_RELATIVE, COLOR_ABSOLUTE, case.name)
                within("meanG", s.green, baseline.green, COLOR_RELATIVE, COLOR_ABSOLUTE, case.name)
                within("meanB", s.blue, baseline.blue, COLOR_RELATIVE, COLOR_ABSOLUTE, case.name)
                if (s.spread <
                    baseline.spread * SPREAD_MIN
                ) {
                    fail("${case.name} spread=%.2f < %.0f%% of vanilla %.2f".format(s.spread, SPREAD_MIN * 100, baseline.spread))
                }
                if (s.spreadShare <
                    baseline.spreadShare * SPREAD_SHARE_MIN
                ) {
                    fail(
                        "${case.name} spread>8=%.4f < %.0f%% of vanilla %.4f".format(
                            s.spreadShare,
                            SPREAD_SHARE_MIN * 100,
                            baseline.spreadShare,
                        ),
                    )
                }
                within("luminance", s.luminance, baseline.luminance, LUMINANCE_RELATIVE, tag = case.name)
                if (!layersOk(
                        s.blueStarShare,
                    )
                ) {
                    fail("${case.name} blueStar=%.5f does not match ${if (gateway) 16 else 15} layers".format(s.blueStarShare))
                }
                val ratio = s.transitions / baseline.transitions
                if (ratio !in
                    TRANSITION_RATIO
                ) {
                    fail("${case.name} transitions/row=%.2f is %.2fx vanilla %.2f".format(s.transitions, ratio, baseline.transitions))
                }
            } else {
                if (s.maxSpread != 0) fail("${case.name} maxSpread=${s.maxSpread}; expected a surface with spread 0")
                // A uniform gray would pass the spread check; the star pattern must keep its contrast.
                within(
                    "lumStd",
                    s.luminanceDeviation,
                    blackOnly.luminanceDeviation,
                    LUMINANCE_DEVIATION_RELATIVE,
                    tag = "${case.name} (vs black_only)",
                )
                within("luminance", s.luminance, blackOnly.luminance, LUMINANCE_RELATIVE, tag = "${case.name} (vs black_only)")
                within("luminance", s.luminance, baseline.luminance, LUMINANCE_RELATIVE, tag = "${case.name} (vs vanilla)")
            }
        }
    }

    private companion object {
        const val FRAMES = 8
        const val FRAME_INTERVAL_TICKS = 40
        const val GATEWAY_BEAM_TICKS = 200
        const val COLOR_RELATIVE = 0.15
        const val COLOR_ABSOLUTE = 3.0
        const val LUMINANCE_RELATIVE = 0.15
        const val SPREAD_MIN = 0.7
        const val SPREAD_SHARE_MIN = 0.8
        const val LUMINANCE_DEVIATION_RELATIVE = 0.25
        const val PORTAL_BLUE_STAR_MAX = 0.0003
        val GATEWAY_BLUE_STAR_RANGE = 0.004..0.010
        val TRANSITION_RATIO = 0.82..1.23
    }
}
