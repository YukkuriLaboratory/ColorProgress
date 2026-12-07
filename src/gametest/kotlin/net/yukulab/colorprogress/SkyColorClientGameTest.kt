package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.CloudStatus
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

/**
 * The Overworld sky background (day dome and sunset glow) is the color of LIGHT_BLUE, not of its hue: only LIGHT_BLUE
 * restores it (BLUE alone leaves it gray). The sun, which another program draws, and a blue wool block keep their
 * own judgement, so they act as controls that the change does not reach beyond the background.
 */
class SkyColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { world ->
            for (scene in SCENES) {
                prepareScene(context, world, scene)
                setIrisShadersEnabled(context, false)
                context.waitTicks(5)
                val vanilla = readScreenshot(takeScreenshot(context, "sky-${scene.name}-vanilla"))
                println(
                    "ColorProgress sky evidence: ${scene.name}/vanilla(shader off) mean=${meanRgb(
                        vanilla,
                    )} sampleTop=${sampleTop(vanilla)}",
                )
                setIrisShadersEnabled(context, true)
                setShaderState(context, ALL)
                context.waitTicks(3)
                val clear = readScreenshot(takeScreenshot(context, "sky-${scene.name}-all-clear"))
                world.server.runOnServer(
                    FailableConsumer { server ->
                        val level = server.overworld()
                        for (dx in 0..1) {
                            for (dy in 0..1) {
                                level.setBlockAndUpdate(scene.woolPos(dx, dy), Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState())
                            }
                        }
                    },
                )
                context.waitTick()
                world.connection.waitForClientboundPackets()
                waitForSceneCompiledAndVisible(context, scene.woolPos(0, 0))
                val all = readScreenshot(takeScreenshot(context, "sky-${scene.name}-all"))
                val wool = pixels(all) { x, y -> differs(all, clear, x, y, WOOL_DIFFERENCE) }
                val woolSet = dilate(wool, all, 3)
                val sunBox = scene.sunBox
                val sky = pixels(all) { x, y -> (x to y) !in woolSet && (sunBox == null || !sunBox.contains(x, y)) }
                val ring = if (sunBox == null) {
                    emptyList()
                } else {
                    pixels(all) { x, y ->
                        val rgb = Rgb.fromArgb(all.getRGB(x, y))
                        sunBox.contains(x, y) && rgb.red >= SUN_RING_RED && rgb.green >= SUN_RING_GREEN &&
                            rgb.blue in SUN_RING_BLUE && rgb.channelSpread >= SUN_RING_SPREAD
                    }
                }
                println(
                    "ColorProgress sky evidence: ${scene.name} regions sky=${sky.size} wool=${wool.size} sunRing=${ring.size} " +
                        "sunBox=$sunBox firstSky=${sky.first()} firstWool=${wool.firstOrNull()}",
                )
                check(sky.size >= MIN_SKY_PIXELS) { "${scene.name}: sky region too small: ${sky.size}" }
                check(wool.size >= MIN_WOOL_PIXELS) { "${scene.name}: wool region too small: ${wool.size}" }
                for (case in CASES) {
                    setShaderState(context, case.mask)
                    context.waitTicks(3)
                    val image = readScreenshot(takeScreenshot(context, "sky-${scene.name}-${case.name}"))
                    val skyRetained = sky.count { (x, y) ->
                        Rgb.fromArgb(image.getRGB(x, y)).maxChannelDifference(Rgb.fromArgb(clear.getRGB(x, y))) <=
                            RETAIN_TOLERANCE
                    }
                    val skyGray = sky.count { (x, y) -> Rgb.fromArgb(image.getRGB(x, y)).channelSpread <= GRAY_SPREAD }
                    val woolColored = wool.count { (x, y) -> Rgb.fromArgb(image.getRGB(x, y)).channelSpread >= WOOL_COLORED_SPREAD }
                    val woolGray = wool.count { (x, y) -> Rgb.fromArgb(image.getRGB(x, y)).channelSpread <= GRAY_SPREAD }
                    val ringGray = ring.count { (x, y) -> Rgb.fromArgb(image.getRGB(x, y)).channelSpread <= RING_GRAY_SPREAD }
                    val representative = sky[sky.size / 2].let { (x, y) ->
                        "($x,$y):${Rgb.fromArgb(clear.getRGB(x, y))}->${Rgb.fromArgb(image.getRGB(x, y))}"
                    }
                    val evidence = "${scene.name}/${case.name} skyRetained=$skyRetained/${sky.size} skyGray=$skyGray/${sky.size} " +
                        "woolColored=$woolColored/${wool.size} woolGray=$woolGray/${wool.size} ringGray=$ringGray/${ring.size} " +
                        "sky=$representative"
                    println("ColorProgress sky evidence: $evidence")
                    val skyShouldBeRestored = case.skyRestored
                    if (skyShouldBeRestored && skyRetained < sky.size * SKY_RATIO) failures += "sky not restored: $evidence"
                    if (!skyShouldBeRestored && skyGray < sky.size * SKY_RATIO) failures += "sky not gray: $evidence"
                    val woolShouldBeColored = case.mask and bit(DyeColor.BLUE) != 0
                    if (woolShouldBeColored && woolColored < wool.size * WOOL_RATIO) failures += "wool lost its color: $evidence"
                    if (!woolShouldBeColored && woolGray < wool.size * WOOL_RATIO) failures += "wool not gray: $evidence"
                    if (ring.size >= MIN_RING_PIXELS && case.mask != ALL && ringGray < ring.size * RING_RATIO) {
                        failures += "sun was restored by the sky color: $evidence"
                    }
                }
                setShaderState(context, ALL)
                world.server.runOnServer(
                    FailableConsumer { server ->
                        for (dx in 0..1) {
                            for (dy in 0..1) server.overworld().setBlockAndUpdate(scene.woolPos(dx, dy), Blocks.AIR.defaultBlockState())
                        }
                    },
                )
            }
        }
        check(failures.isEmpty()) { "Sky color failures:\n${failures.joinToString("\n")}" }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun prepareScene(context: ClientGameTestContext, world: TestSingleplayerContext, scene: Scene) {
        world.server.runOnServer(
            FailableConsumer { server ->
                val source = server.createCommandSourceStack()
                server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_weather false")
                server.commands.performPrefixedCommand(source, "weather clear")
                server.commands.performPrefixedCommand(source, "time set ${scene.time}")
                val player = world.connection.serverPlayer
                player.setGameMode(GameType.SPECTATOR)
                player.teleportTo(server.overworld(), PLAYER_X, PLAYER_Y, PLAYER_Z, emptySet(), scene.yaw, scene.pitch, false)
            },
        )
        context.runOnClient(
            FailableConsumer { client ->
                client.options.cloudStatus().set(CloudStatus.OFF)
                client.options.bobView().set(false)
                client.options.fov().set(70)
            },
        )
        context.waitTick()
        world.connection.waitForClientboundPackets()
        world.connection.waitForChunksRender()
    }

    private fun differs(a: BufferedImage, b: BufferedImage, x: Int, y: Int, threshold: Int) =
        Rgb.fromArgb(a.getRGB(x, y)).maxChannelDifference(Rgb.fromArgb(b.getRGB(x, y))) > threshold

    private fun pixels(image: BufferedImage, predicate: (Int, Int) -> Boolean): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        for (y in 0 until image.height step SAMPLE_STEP) {
            for (x in 0 until image.width step SAMPLE_STEP) {
                if (predicate(x, y)) result += x to y
            }
        }
        return result
    }

    private fun dilate(points: List<Pair<Int, Int>>, image: BufferedImage, steps: Int): Set<Pair<Int, Int>> {
        val result = mutableSetOf<Pair<Int, Int>>()
        for ((x, y) in points) {
            for (dx in -steps..steps) {
                for (dy in -steps..steps) result += (x + dx * SAMPLE_STEP) to (y + dy * SAMPLE_STEP)
            }
        }
        return result.filter { (x, y) -> x in 0 until image.width && y in 0 until image.height }.toSet()
    }

    private fun meanRgb(image: BufferedImage): String {
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0
        for (y in 0 until image.height step SAMPLE_STEP) {
            for (x in 0 until image.width step SAMPLE_STEP) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                r += rgb.red
                g += rgb.green
                b += rgb.blue
                n++
            }
        }
        return "(${r / n},${g / n},${b / n})"
    }

    private fun sampleTop(image: BufferedImage) = Rgb.fromArgb(image.getRGB(image.width / 2, image.height / 10))

    private class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun contains(x: Int, y: Int) = x in left..right && y in top..bottom

        override fun toString() = "[$left,$top..$right,$bottom]"
    }

    private class Scene(val name: String, val time: Int, val yaw: Float, val pitch: Float, val lateral: Int, val sunBox: Box?) {
        private val forwardX = -Math.sin(Math.toRadians(yaw.toDouble())).let { Math.round(it).toInt() }
        private val forwardZ = Math.cos(Math.toRadians(yaw.toDouble())).let { Math.round(it).toInt() }

        fun woolPos(dx: Int, dy: Int) = BlockPos(
            PLAYER_X.toInt() + forwardX * WOOL_DISTANCE + if (forwardX == 0) dx + lateral else 0,
            PLAYER_Y.toInt() + WOOL_RISE + dy,
            PLAYER_Z.toInt() + forwardZ * WOOL_DISTANCE + if (forwardZ == 0) dx + lateral else 0,
        )
    }

    private class Case(val name: String, val mask: Int, val skyRestored: Boolean)

    private companion object {
        const val ALL = 65535
        const val PLAYER_X = 0.5
        const val PLAYER_Y = 70.0
        const val PLAYER_Z = 0.5
        const val WOOL_DISTANCE = 4
        const val WOOL_RISE = 2
        const val SAMPLE_STEP = 3
        const val WOOL_DIFFERENCE = 12
        const val RETAIN_TOLERANCE = 8
        const val GRAY_SPREAD = 6
        const val WOOL_COLORED_SPREAD = 20
        const val RING_GRAY_SPREAD = 10
        const val SUN_RING_RED = 235
        const val SUN_RING_GREEN = 225
        val SUN_RING_BLUE = 60..175
        const val SUN_RING_SPREAD = 60
        const val MIN_SKY_PIXELS = 4000
        const val MIN_WOOL_PIXELS = 200
        const val MIN_RING_PIXELS = 20
        const val SKY_RATIO = 0.97
        const val WOOL_RATIO = 0.9
        const val RING_RATIO = 0.9

        fun bit(vararg dyes: DyeColor) = dyes.fold(0) { acc, dye -> acc or (1 shl dye.ordinal) }

        val SCENES = listOf(
            Scene("noon", 6000, 0f, -35f, 0, null),
            Scene("sunset", 12600, 90f, -10f, 3, Box(330, 190, 520, 360)),
        )

        val CASES = listOf(
            Case("locked", 0, false),
            Case("blue", bit(DyeColor.BLUE), false),
            Case("lightblue", bit(DyeColor.LIGHT_BLUE), true),
        )
    }
}
