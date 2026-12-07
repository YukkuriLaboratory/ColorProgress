package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.CloudStatus
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

/**
 * Shulkers are drawn in PURPLE whatever their dye, and the sulfur cube body in YELLOW. The block a sulfur cube swallowed
 * is no part of its body: it is judged like the same block placed alone (a reference block beside the cube), whether
 * it has a color id of its own or not.
 *
 * Every specimen is captured alone with everything unlocked: its pixels (the difference to the empty scene) are the
 * region compared across the masks. Pixels are judged by their channel spread against the all-unlocked capture.
 */
class MobColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val source = server.createCommandSourceStack()
                    server.commands.performPrefixedCommand(source, "time set noon")
                    server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                    world.connection.serverPlayer.setGameMode(GameType.SPECTATOR)
                    val white = Blocks.CONCRETE.white().defaultBlockState()
                    for (x in -6..6) {
                        for (z in -6..6) {
                            level.setBlockAndUpdate(BlockPos(x, 64, z), white)
                            for (y in 65..70) {
                                level.setBlockAndUpdate(BlockPos(x, y, z), if (z == 4) white else Blocks.AIR.defaultBlockState())
                            }
                        }
                    }
                    world.connection.serverPlayer.teleportTo(level, 0.5, 65.0, -3.0, emptySet(), 0f, 0f, false)
                },
            )
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(35)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                    client.options.cloudStatus().set(CloudStatus.OFF)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(1, 65, 0))
            world.connection.waitForChunksRender()
            setShaderState(context, ALL)
            waitForSceneCompiledAndVisible(context, BlockPos(0, 65, 0))
            val empty = capture(context, "empty")
            try {
                for (specimen in SPECIMENS) {
                    world.server.runOnServer(
                        FailableConsumer { server ->
                            val source = server.createCommandSourceStack()
                            server.commands.performPrefixedCommand(source, "kill @e[type=!player]")
                            server.overworld().setBlockAndUpdate(REFERENCE_POS, Blocks.AIR.defaultBlockState())
                        },
                    )
                    context.waitTick()
                    applyMask(context, ALL)
                    failures += evaluate(context, world, specimen, empty)
                }
            } finally {
                applyMask(context, 0)
                context.runOnClient(FailableConsumer { it.options.fov().set(70) })
            }
        }
        check(failures.isEmpty()) { "Mob color failures:\n${failures.joinToString("\n")}" }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun capture(context: ClientGameTestContext, name: String): BufferedImage = readScreenshot(takeScreenshot(context, "mob-$name"))

    private fun spawn(
        world: net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext,
        specimen: Specimen,
        withBlock: Boolean,
    ) {
        world.server.runOnServer(
            FailableConsumer { server ->
                val source = server.createCommandSourceStack()
                server.commands.performPrefixedCommand(source, "kill @e[type=!player]")
                val nbt = if (withBlock &&
                    specimen.block != null
                ) {
                    specimen.nbt.removeSuffix("}") +
                        ",equipment:{body:{id:\"minecraft:${specimen.block}\",count:1}}}"
                } else {
                    specimen.nbt
                }
                server.commands.performPrefixedCommand(source, "summon minecraft:${specimen.entity} 0.5 65.0 0.5 $nbt")
            },
        )
    }

    private fun settle(context: ClientGameTestContext, world: net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext) {
        context.waitTicks(SPAWN_SETTLE_TICKS)
        world.connection.waitForClientboundPackets()
    }

    private fun evaluate(
        context: ClientGameTestContext,
        world: net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext,
        specimen: Specimen,
        emptyScene: BufferedImage,
    ): List<String> {
        val problems = mutableListOf<String>()
        val block = specimen.block
        var reference: List<Pair<Int, Int>> = emptyList()
        var emptyWithReference = emptyScene
        if (block != null) {
            world.server.runOnServer(
                FailableConsumer { server ->
                    server.overworld().setBlockAndUpdate(REFERENCE_POS, blockState(block))
                },
            )
            context.waitTicks(3)
            world.connection.waitForClientboundPackets()
            waitForSceneCompiledAndVisible(context, REFERENCE_POS)
            emptyWithReference = capture(context, "${specimen.name}-empty")
            reference = region(emptyWithReference, emptyScene)
            check(reference.size >= MIN_REGION) { "${specimen.name}: reference block missing (${reference.size} pixels)" }
        }
        // A cube holding a block is compared with the bare cube: the translucent body overlays the block.
        val bareAll = if (block != null) {
            spawn(world, specimen, withBlock = false)
            settle(context, world)
            capture(context, "${specimen.name}-bare-all")
        } else {
            null
        }
        val bareMasked = mutableMapOf<String, BufferedImage>()
        if (bareAll != null) {
            for (mask in specimen.masks) {
                applyMask(context, mask.value)
                bareMasked[mask.key] = capture(context, "${specimen.name}-bare-${mask.key}")
            }
            applyMask(context, ALL)
        }
        spawn(world, specimen, withBlock = true)
        settle(context, world)
        val all = capture(context, "${specimen.name}-all")
        val referenceSet = reference.toSet()
        val body = region(all, emptyWithReference).filter { it !in referenceSet }
        val bodySet = body.toSet()
        val inner = if (bareAll != null) region(all, bareAll, INNER_THRESHOLD).filter { it in bodySet } else emptyList()
        println(
            "ColorProgress mob evidence: ${specimen.name} regions body=${body.size} inner=${inner.size} reference=${reference.size} " +
                "firstBody=${body.firstOrNull()}",
        )
        check(body.size >= MIN_REGION) { "${specimen.name}: no entity pixels (${body.size})" }
        if (bareAll != null) check(inner.size >= MIN_REGION) { "${specimen.name}: swallowed block not visible (${inner.size} pixels)" }
        for ((maskName, mask) in specimen.masks) {
            applyMask(context, mask)
            val image = capture(context, "${specimen.name}-$maskName")
            if (specimen.bodyColoredBy != null) {
                val expectColored = mask and (1 shl specimen.bodyColoredBy.ordinal) != 0
                val kept = body.count { (x, y) -> spread(image, x, y) >= spread(all, x, y) * 0.5 }
                val gray = body.count { (x, y) -> spread(image, x, y) <= GRAY_SPREAD }
                val evidence = "${specimen.name}/$maskName body kept=$kept gray=$gray of ${body.size} " +
                    "sample=${sample(body, all, image)}"
                println("ColorProgress mob evidence: $evidence")
                if (expectColored && kept < body.size * RATIO) problems += "body lost its color: $evidence"
                if (!expectColored && gray < body.size * RATIO) problems += "body not gray: $evidence"
            }
            if (bareAll != null) {
                val bare = bareMasked.getValue(maskName)
                val allDelta = inner.sumOf { (x, y) -> spread(all, x, y) }.toDouble() / inner.size
                val delta = inner.sumOf { (x, y) -> spread(image, x, y) }.toDouble() / inner.size
                val bareSpread = inner.sumOf { (x, y) -> spread(bare, x, y) }.toDouble() / inner.size
                val innerRatio = if (allDelta > MIN_DELTA) (delta / allDelta).coerceIn(0.0, 1.5) else Double.NaN
                val referenceRatio = if (reference.isEmpty()) {
                    Double.NaN
                } else {
                    val allSpread = reference.sumOf { (x, y) -> spread(all, x, y) }.toDouble() / reference.size
                    val maskSpread = reference.sumOf { (x, y) -> spread(image, x, y) }.toDouble() / reference.size
                    (maskSpread / allSpread).coerceIn(0.0, 1.5)
                }
                val evidence =
                    "${specimen.name}/$maskName inner spread=${"%.1f".format(
                        delta,
                    )} allSpread=${"%.1f".format(allDelta)} bareSpread=${"%.1f".format(bareSpread)} " +
                        "innerRatio=${"%.2f".format(innerRatio)} referenceRatio=${"%.2f".format(referenceRatio)} " +
                        "innerPixels=${inner.size} referencePixels=${reference.size}"
                println("ColorProgress mob evidence: $evidence")
                val expected = specimen.innerFollows[maskName]
                if (expected != null && !innerRatio.isNaN()) {
                    if (expected && innerRatio < INNER_COLORED) problems += "swallowed block lost its own color: $evidence"
                    if (!expected && innerRatio > INNER_GRAY) problems += "swallowed block follows the cube body: $evidence"
                }
                if (!innerRatio.isNaN() && !referenceRatio.isNaN() && specimen.compareWithReference &&
                    kotlin.math.abs(innerRatio - referenceRatio) > REFERENCE_TOLERANCE
                ) {
                    problems += "swallowed block differs from the same block placed alone: $evidence"
                }
            }
        }
        applyMask(context, ALL)
        return problems
    }

    private fun blockState(name: String) = net.minecraft.core.registries.BuiltInRegistries.BLOCK
        .getValue(net.minecraft.resources.Identifier.withDefaultNamespace(name)).defaultBlockState()

    private fun sample(points: List<Pair<Int, Int>>, before: BufferedImage, after: BufferedImage): String {
        val (x, y) = points[points.size / 2]
        return "($x,$y):${Rgb.fromArgb(before.getRGB(x, y))}->${Rgb.fromArgb(after.getRGB(x, y))}"
    }

    private fun spread(image: BufferedImage, x: Int, y: Int) = Rgb.fromArgb(image.getRGB(x, y)).channelSpread

    private fun region(a: BufferedImage, b: BufferedImage, threshold: Int = REGION_THRESHOLD): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        for (y in 0 until a.height step 2) {
            for (x in 0 until a.width step 2) {
                if (Rgb.fromArgb(a.getRGB(x, y)).maxChannelDifference(Rgb.fromArgb(b.getRGB(x, y))) > threshold) result += x to y
            }
        }
        return result
    }

    private class Specimen(
        val name: String,
        val entity: String,
        val nbt: String,
        val masks: Map<String, Int>,
        val bodyColoredBy: DyeColor?,
        val block: String? = null,
        val innerFollows: Map<String, Boolean> = emptyMap(),
        val compareWithReference: Boolean = false,
    )

    private companion object {
        const val ALL = 65535
        const val SPAWN_SETTLE_TICKS = 100
        const val REGION_THRESHOLD = 12
        const val INNER_THRESHOLD = 40
        const val MIN_REGION = 300
        const val GRAY_SPREAD = 8
        const val RATIO = 0.9
        const val MIN_DELTA = 12.0
        const val INNER_COLORED = 0.6
        const val INNER_GRAY = 0.45
        const val REFERENCE_TOLERANCE = 0.35
        val REFERENCE_POS = BlockPos(2, 65, 0)

        fun bit(vararg dyes: DyeColor) = dyes.fold(0) { acc, dye -> acc or (1 shl dye.ordinal) }

        val SHULKER_MASKS = linkedMapOf(
            "locked" to 0,
            "purple" to bit(DyeColor.PURPLE),
            "lightblue" to bit(DyeColor.LIGHT_BLUE),
            "magenta" to bit(DyeColor.MAGENTA),
        )
        val CUBE_MASKS = linkedMapOf(
            "locked" to 0,
            "yellow" to bit(DyeColor.YELLOW),
            "orange" to bit(DyeColor.ORANGE),
            "brown" to bit(DyeColor.BROWN),
            "purple" to bit(DyeColor.PURPLE),
        )

        val SPECIMENS = listOf(
            Specimen("shulker-plain", "shulker", "{NoAI:1b,Silent:1b,NoGravity:1b}", SHULKER_MASKS, DyeColor.PURPLE),
            Specimen("shulker-lightblue", "shulker", "{NoAI:1b,Silent:1b,NoGravity:1b,Color:3b}", SHULKER_MASKS, DyeColor.PURPLE),
            Specimen("cube-bare", "sulfur_cube", "{NoAI:1b,Silent:1b,NoGravity:1b,Size:1}", CUBE_MASKS, DyeColor.YELLOW),
            Specimen(
                "cube-command-block",
                "sulfur_cube",
                "{NoAI:1b,Silent:1b,NoGravity:1b,Size:1}",
                CUBE_MASKS,
                null,
                block = "command_block",
                compareWithReference = true,
            ),
            Specimen(
                "cube-clay",
                "sulfur_cube",
                "{NoAI:1b,Silent:1b,NoGravity:1b,Size:1}",
                CUBE_MASKS,
                null,
                block = "clay",
            ),
            Specimen(
                "cube-acacia-planks",
                "sulfur_cube",
                "{NoAI:1b,Silent:1b,NoGravity:1b,Size:1}",
                CUBE_MASKS,
                null,
                block = "acacia_planks",
                innerFollows = mapOf("yellow" to false, "orange" to true),
                compareWithReference = true,
            ),
        )
    }
}
