package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.CloudStatus
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.RandomSource
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.portal.ToriiPortalBlock
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.tan

/** Both real torii structures must keep their frame around six animated, translucent black portal cells. */
class ToriiPortalParticleClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        val originalFovEffect = context.computeOnClient(FailableFunction { it.options.fovEffectScale().get() })
        context.worldBuilder().create().use { world ->
            val entrance = BlockPos(0, 125, 0)
            // The EAST gate gets its own site: placed on the NORTH gate's origin, its volume would overwrite that gate.
            val entranceEast = entrance.east(EAST_GATE_OFFSET)
            world.server.runOnServer(
                FailableConsumer { server ->
                    BossFightState.get(server).apply {
                        bossContentUnlocked = false
                        fightActive = false
                    }
                    for ((level, anchor, facing) in listOf(
                        Triple<ServerLevel, BlockPos, Direction>(server.overworld(), entrance, Direction.NORTH),
                        Triple(
                            checkNotNull(server.getLevel(ModBossDimension.KEY)),
                            ToriiStructure.RETURN_ANCHOR,
                            Direction.NORTH,
                        ),
                        Triple<ServerLevel, BlockPos, Direction>(server.overworld(), entranceEast, Direction.EAST),
                    )) {
                        for (pos in ToriiStructure.volumePositions(anchor, facing)) level.getChunkAt(pos)
                        check(ToriiStructure.place(level, anchor, facing))
                        check(ToriiStructure.hasPortal(level, anchor, facing))
                    }
                    world.connection.serverPlayer.setGameMode(GameType.SPECTATOR)
                },
            )
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.renderDistance().set(5)
                    client.options.broadcastOptions()
                    client.options.fov().set(60)
                    client.options.fovEffectScale().set(0.0)
                    client.options.bobView().set(false)
                    client.options.cloudStatus().set(CloudStatus.OFF)
                    client.options.chunkSectionFadeInTime().set(0.0)
                    if (!client.gui.hud.isHidden) client.gui.hud.toggle()
                },
            )
            try {
                for ((scene, facing) in listOf(
                    "entrance" to Direction.NORTH,
                    "return" to Direction.NORTH,
                    "entrance-east" to Direction.EAST,
                )) {
                    val anchor = when (scene) {
                        "return" -> ToriiStructure.RETURN_ANCHOR
                        "entrance-east" -> entranceEast
                        else -> entrance
                    }
                    for ((mode, mask, shaders) in modes) {
                        for (back in listOf(false, true)) {
                            val side = if (back) "back" else "front"
                            val label = "$scene-$mode-$side"
                            val axis = facing.opposite.toYRot().let { y -> if (back) y + 180 else y }
                            world.server.runOnServer(
                                FailableConsumer { server ->
                                    val level =
                                        if (scene == "return") {
                                            checkNotNull(server.getLevel(ModBossDimension.KEY))
                                        } else {
                                            server.overworld()
                                        }
                                    backdrop(level, anchor, back, facing)
                                    ToriiStructure.portalPositions(anchor, facing).forEach {
                                        level.setBlockAndUpdate(it, Blocks.AIR.defaultBlockState())
                                    }
                                    val camera = cameraPosition(anchor, facing, back)
                                    world.connection.serverPlayer.teleportTo(
                                        level,
                                        camera.x,
                                        camera.y,
                                        camera.z,
                                        emptySet(),
                                        axis,
                                        0f,
                                        false,
                                    )
                                },
                            )
                            context.waitTick()
                            world.connection.waitForClientboundPackets()
                            context.input.lookAt(axis, 0f)
                            setShaderState(context, mask, shaders)
                            world.connection.waitForChunksRender(false)
                            waitForSceneCompiledAndVisible(context, anchor.above(3))
                            context.waitTicks(12)
                            fun capture(stage: String, clearParticles: Boolean = true): BufferedImage {
                                if (clearParticles) context.runOnClient(FailableConsumer { it.particleEngine.clearParticles() })
                                return readScreenshot(takeScreenshot(context, "torii-$label-$stage"))
                            }
                            val open = capture("open")
                            world.server.runOnServer(
                                FailableConsumer {
                                    val level = world.connection.serverPlayer.level()
                                    ToriiStructure.portalPositions(anchor, facing).forEach {
                                        level.setBlockAndUpdate(
                                            it,
                                            ModBlocks.TORII_PORTAL.defaultBlockState().setValue(ToriiPortalBlock.FACING, facing),
                                        )
                                    }
                                    check(ToriiStructure.hasPortal(level, anchor, facing))
                                },
                            )
                            context.waitTick()
                            world.connection.waitForClientboundPackets()
                            world.connection.waitForChunksRender(false)
                            context.waitTicks(4)
                            val first = capture("mist-a")
                            // Keep normal ticking: freezing the server also freezes the animated block atlas in 26.3.
                            context.waitTicks(8)
                            val animated = capture("mist-b")
                            val random = RandomSource.create(8128L)
                            repeat(12) {
                                context.runOnClient(
                                    FailableConsumer { client ->
                                        val level = checkNotNull(client.level)
                                        for (pos in ToriiStructure.portalPositions(anchor, facing)) {
                                            val state = level.getBlockState(pos)
                                            check(state.`is`(ModBlocks.TORII_PORTAL))
                                            state.block.animateTick(state, level, pos, random)
                                        }
                                    },
                                )
                                context.waitTick()
                            }
                            capture("particles", false)
                            // Isolate the real callback's particles from the independently animated block texture.
                            world.server.runOnServer(
                                FailableConsumer {
                                    val level = world.connection.serverPlayer.level()
                                    ToriiStructure.portalPositions(anchor, facing).forEach {
                                        level.setBlockAndUpdate(it, Blocks.AIR.defaultBlockState())
                                    }
                                },
                            )
                            context.waitTick()
                            world.connection.waitForClientboundPackets()
                            world.connection.waitForChunksRender(false)
                            val particles = capture("particles-only", false)
                            world.server.runOnServer(
                                FailableConsumer {
                                    val level = world.connection.serverPlayer.level()
                                    ToriiStructure.portalPositions(anchor, facing).forEach {
                                        level.setBlockAndUpdate(
                                            it,
                                            ModBlocks.TORII_PORTAL.defaultBlockState().setValue(ToriiPortalBlock.FACING, facing),
                                        )
                                    }
                                    check(ToriiStructure.hasPortal(level, anchor, facing))
                                },
                            )
                            for (assertion in listOf<() -> Unit>(
                                { assertMist(label, open, first, animated) },
                                { assertFrame(label, first, back, scene == "return" || mode != "locked") },
                                { assertParticles(label, open, particles) },
                            )) {
                                try {
                                    assertion()
                                } catch (failure: IllegalStateException) {
                                    failures += "$label: ${failure.message}"
                                }
                            }
                        }
                    }
                }
            } finally {
                setShaderState(context, 0, true)
                context.runOnClient(
                    FailableConsumer {
                        if (it.gui.hud.isHidden) it.gui.hud.toggle()
                        it.options.fovEffectScale().set(originalFovEffect)
                    },
                )
            }
        }
        check(failures.isEmpty()) { "Torii visual failures:\n${failures.joinToString("\n")}" }
    }

    /**
     * The camera stands [VIEW_DEPTH] blocks from the portal plane (the middle of the opening's block layer) on the
     * opening's centre line, in front of the gate or behind it. The pixel projection below assumes exactly this.
     */
    private fun cameraPosition(anchor: BlockPos, facing: Direction, back: Boolean): Vec3 {
        val width = facing.clockWise
        val distance = if (back) -VIEW_DEPTH else VIEW_DEPTH
        val center = Vec3.atCenterOf(anchor)
        return Vec3(
            center.x + width.stepX * 0.5 + facing.stepX * distance,
            anchor.y - 0.12,
            center.z + width.stepZ * 0.5 + facing.stepZ * distance,
        )
    }

    private fun backdrop(level: ServerLevel, anchor: BlockPos, back: Boolean, facing: Direction) {
        val width = facing.clockWise
        for (a in -5..6) {
            for (y in -1..8) {
                for (d in listOf(-3, 3)) {
                    val behind = d == if (back) 3 else -3
                    val block = when {
                        !behind -> Blocks.AIR
                        (a + y) and 1 == 0 -> Blocks.CONCRETE.white()
                        else -> Blocks.CONCRETE.black()
                    }
                    level.setBlockAndUpdate(
                        anchor.relative(width, a).relative(facing, d).above(y),
                        block.defaultBlockState(),
                    )
                }
            }
        }
    }

    private fun assertMist(label: String, open: BufferedImage, first: BufferedImage, animated: BufferedImage) {
        var animatedPixels = 0
        var samples = 0
        val cellEvidence = mutableListOf<String>()
        for (column in 0..1) {
            for (row in 0..2) {
                val box = projectedBox(open, column + 0.12, row + 0.12, column + 0.88, row + 0.88)
                val white = pixels(box).filter { (x, y) -> Rgb.fromArgb(open.getRGB(x, y)).let { minOf(it.red, it.green, it.blue) > 60 } }
                val black = pixels(box).filter { (x, y) -> brightness(Rgb.fromArgb(open.getRGB(x, y))) < 35 }
                var darkNeutral = 0
                var translucent = 0
                var lightSum = 0
                var maxResidual = 0.0
                var ratioSum = 0.0
                for ((x, y) in white) {
                    val before = Rgb.fromArgb(open.getRGB(x, y))
                    val color = Rgb.fromArgb(first.getRGB(x, y))
                    val next = Rgb.fromArgb(animated.getRGB(x, y))
                    val ratio = brightness(color).toDouble() / brightness(before)
                    // A black tint of animated opacity only dims what is behind it (after = before * k, same k in
                    // every channel). The backdrop is lit bluish, so its channel spread scales with k and an absolute
                    // "R~G~B" test depends on the animation phase. Measure the colour added on top of the uniformly
                    // dimmed backdrop instead: a purple (or any other hue) tint leaves a large residual.
                    val residual = maxOf(
                        abs(color.red - before.red * ratio),
                        abs(color.green - before.green * ratio),
                        abs(color.blue - before.blue * ratio),
                    )
                    maxResidual = maxOf(maxResidual, residual)
                    ratioSum += ratio
                    if (residual <= maxTintResidual && ratio < 0.65) darkNeutral++
                    if (ratio in 0.035..0.65) translucent++
                    if (abs(brightness(color) - brightness(next)) >= 6) animatedPixels++
                    lightSum += brightness(color)
                }
                samples += white.size
                val lightMean = if (white.isEmpty()) 0 else lightSum / white.size
                val darkMean = if (black.isEmpty()) {
                    0
                } else {
                    black.sumOf { (x, y) -> brightness(Rgb.fromArgb(first.getRGB(x, y))) } /
                        black.size
                }
                val rgb = white.take(2).map { (x, y) -> "($x,$y):${Rgb.fromArgb(open.getRGB(x, y))}->${Rgb.fromArgb(first.getRGB(x, y))}" }
                cellEvidence +=
                    "cell=$column,$row white=${white.size} neutral=$darkNeutral translucent=$translucent " +
                    "meanDimRatio=${"%.3f".format(if (white.isEmpty()) 0.0 else ratioSum / white.size)} " +
                    "maxTintResidual=${"%.2f".format(maxResidual)} light=$lightMean dark=$darkMean RGB=$rgb"
                check(white.size >= 30) { "Checker fixture is missing behind cell $column,$row" }
                check(darkNeutral >= white.size * 0.85) { "Cell $column,$row is not covered by neutral dark mist: ${cellEvidence.last()}" }
                check(translucent >= white.size * 0.80) { "Cell $column,$row is opaque or missing: ${cellEvidence.last()}" }
                check(lightMean >= darkMean + 8) { "The checker behind cell $column,$row is not visible through the mist" }
            }
        }
        println("Torii $label mist: animated=$animatedPixels/$samples, cells=$cellEvidence")
        check(animatedPixels >= samples / 10) { "The dark mist texture does not change over time" }
    }

    private fun assertFrame(label: String, image: BufferedImage, back: Boolean, redExpected: Boolean) {
        fun sample(x: Double, y: Double, depth: Double = VIEW_DEPTH): Rgb {
            val px = (image.width / 2.0 + (if (back) -1 else 1) * (1.0 - x) * focal(image) / depth).toInt()
            val py = (image.height / 2.0 + (1.5 - y) * focal(image) / depth).toInt()
            return Rgb.fromArgb(image.getRGB(px, py))
        }
        val pillars = listOf(sample(-0.5, 1.5), sample(2.5, 1.5), sample(1.0, 3.5))
        val roof = sample(1.0, 6.25)
        val floor = sample(1.0, -0.5, 9.0)
        println("Torii $label frame: pillars=$pillars, roof=$roof, floor=$floor")
        if (redExpected) {
            check(pillars.all { it.red > it.green + 25 && it.red > it.blue + 25 }) { "The full red pillars and crossbar are missing" }
        } else {
            check(pillars.all { it.channelSpread <= 8 && brightness(it) > 20 }) { "The locked frame lost its gray pillars" }
        }
        check(brightness(roof) < 45) { "The black roof is missing" }
        // The arena's dim lighting renders the return gate's patterned floor around brightness 39.
        check(floor.channelSpread <= 20 && brightness(floor) in 30..220) { "The stone floor is not one block below the opening" }
    }

    private fun assertParticles(label: String, before: BufferedImage, after: BufferedImage) {
        val region = projectedBox(before, -1.2, -0.8, 3.2, 3.8)
        var black = 0
        var purple = 0
        val evidence = mutableListOf<String>()
        for ((x, y) in pixels(region)) {
            val a = Rgb.fromArgb(before.getRGB(x, y))
            val b = Rgb.fromArgb(after.getRGB(x, y))
            if (b.red > b.green + 25 && b.blue > b.green + 45) purple++
            if (brightness(a) - brightness(b) > 25 && brightness(b) < 20 && b.channelSpread <= 8) {
                black++
                if (evidence.size < 3) evidence += "($x,$y):$a->$b"
            }
        }
        println("Torii $label particles: blackWithoutMistPlane=$black purple=$purple RGB=$evidence")
        check(black >= 24) { "The block callback did not produce visible black particles" }
        check(purple <= 2) { "Purple portal particles remain" }
    }

    private fun focal(image: BufferedImage): Double = image.height / (2 * tan(Math.toRadians(30.0)))

    private fun projectedBox(image: BufferedImage, x0: Double, y0: Double, x1: Double, y1: Double): Box = Box(
        (image.width / 2.0 + (x0 - 1.0) * focal(image) / VIEW_DEPTH).toInt(),
        (image.height / 2.0 + (1.5 - y1) * focal(image) / VIEW_DEPTH).toInt(),
        (image.width / 2.0 + (x1 - 1.0) * focal(image) / VIEW_DEPTH).toInt(),
        (image.height / 2.0 + (1.5 - y0) * focal(image) / VIEW_DEPTH).toInt(),
    )

    private fun pixels(box: Box): List<Pair<Int, Int>> = (box.top..box.bottom).flatMap { y -> (box.left..box.right).map { x -> x to y } }

    private fun brightness(rgb: Rgb): Int = (rgb.red + rgb.green + rgb.blue) / 3

    private data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private data class Mode(val label: String, val mask: Int, val shaders: Boolean)

    // Largest per-channel deviation (0-255) from "backdrop uniformly dimmed by the mist" still counted as colourless.
    private val maxTintResidual = 5.0

    private val modes = listOf(Mode("vanilla", 0, false), Mode("locked", 0, true), Mode("unlocked", 65535, true))

    private companion object {
        const val VIEW_DEPTH = 10.5
        const val EAST_GATE_OFFSET = 32
    }
}
