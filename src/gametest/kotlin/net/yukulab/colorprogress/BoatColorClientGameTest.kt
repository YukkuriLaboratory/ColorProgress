package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.network.ColorAssignmentSync
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.SHADER_STATE_TIMEOUT_TICKS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage
import java.util.function.Predicate

/**
 * Report: with YELLOW unlocked, a placed birch boat lost its color. Boat entities render no item, so the
 * shader judged them by HSV (tan -> ORANGE) instead of the dye of the boat item (BROWN). A placed boat must
 * follow its item's color, including color assignment overrides.
 */
class BoatColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val source = server.createCommandSourceStack()
                    server.commands.performPrefixedCommand(source, "time set noon")
                    server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                    world.connection.serverPlayer.setGameMode(GameType.SPECTATOR)
                    val white = Blocks.CONCRETE.white().defaultBlockState()
                    val yellow = Blocks.CONCRETE.yellow().defaultBlockState()
                    for (x in -6..6) {
                        for (z in -6..6) {
                            level.setBlockAndUpdate(BlockPos(x, 64, z), white)
                            for (y in 65..70) {
                                level.setBlockAndUpdate(
                                    BlockPos(x, y, z),
                                    if (z == 4) white else Blocks.AIR.defaultBlockState(),
                                )
                            }
                        }
                    }
                    // A yellow block that follows the YELLOW bit alone, whichever boat is rendered next to it.
                    for (x in 2..3) {
                        for (y in 65..66) level.setBlockAndUpdate(BlockPos(x, y, 4), yellow)
                    }
                    world.connection.serverPlayer.teleportTo(level, 0.5, 65.0, -3.0, emptySet(), 0f, 0f, false)
                },
            )
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(35)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 65, 0))
            world.connection.waitForChunksRender()
            // UNLOCKED_MASK == 65535 renders the unmodified scene, which serves as the per-boat color baseline.
            setShaderState(context, ALL_UNLOCKED)
            waitForSceneCompiledAndVisible(context, BlockPos(0, 65, 0))
            val failures = mutableListOf<String>()
            try {
                val noBoat = readScreenshot(takeScreenshot(context, "boat-color-noboat"))
                val referenceBase = coloredPixels(noBoat, REFERENCE_REGION)
                check(referenceBase.size >= MIN_REFERENCE_PIXELS) { "Reference block missing: ${referenceBase.size}" }
                for (fixture in FIXTURES) {
                    world.server.runOnServer(
                        FailableConsumer { server ->
                            val source = server.createCommandSourceStack()
                            server.commands.performPrefixedCommand(source, "kill @e[type=!player]")
                            server.commands.performPrefixedCommand(
                                source,
                                "summon minecraft:${fixture.entity} 0.5 65.0 0.5 {Rotation:[180f,0f],Silent:1b,NoGravity:1b}",
                            )
                        },
                    )
                    context.waitTick()
                    world.connection.waitForClientboundPackets()
                    applyMask(context, ALL_UNLOCKED)
                    val baseline = readScreenshot(takeScreenshot(context, "boat-color-${fixture.entity}-baseline"))
                    val boatColored = coloredPixels(baseline, BOAT_REGION).filter {
                        Rgb.fromArgb(noBoat.getRGB(it.first, it.second)).channelSpread < COLORED
                    }
                    println("ColorProgress boat evidence: ${fixture.entity} baseline boatColored=${boatColored.size}")
                    check(boatColored.size >= MIN_BOAT_PIXELS) {
                        "${fixture.entity} baseline has too few colored pixels: ${boatColored.size}"
                    }
                    val cases = listOf(
                        Case("locked", 0, false),
                        Case("yellow", bit(DyeColor.YELLOW), fixture.dye == DyeColor.YELLOW),
                        Case("brown", bit(DyeColor.BROWN), fixture.dye == DyeColor.BROWN),
                        Case("green", bit(DyeColor.GREEN), fixture.dye == DyeColor.GREEN),
                        Case("gray", bit(DyeColor.GRAY), fixture.dye == DyeColor.GRAY),
                    )
                    for (case in cases) {
                        applyMask(context, case.mask)
                        failures += evaluate(
                            context,
                            "${fixture.entity}-${case.name}",
                            case,
                            baseline,
                            boatColored,
                            referenceBase,
                        )
                    }

                    // A color assignment on the boat item must carry over to the placed entity, both ways.
                    val item = Identifier.withDefaultNamespace(fixture.entity)
                    val overrideDye = if (fixture.dye == DyeColor.YELLOW) DyeColor.BLUE else DyeColor.YELLOW
                    try {
                        setOverride(context, world.server, item, overrideDye)
                        for (case in listOf(
                            Case("yellow", bit(DyeColor.YELLOW), overrideDye == DyeColor.YELLOW),
                            Case("brown", bit(DyeColor.BROWN), false),
                            *listOfNotNull(
                                overrideDye.takeIf { it != DyeColor.YELLOW }?.let { Case(it.getName(), bit(it), true) },
                            ).toTypedArray(),
                        )) {
                            applyMask(context, case.mask)
                            failures += evaluate(
                                context,
                                "${fixture.entity}-override-${overrideDye.getName()}-${case.name}",
                                case,
                                baseline,
                                boatColored,
                                referenceBase,
                            )
                        }
                    } finally {
                        setOverride(context, world.server, item, null)
                    }
                    // Removing the assignment must hand the entity back to the item's default color.
                    applyMask(context, bit(fixture.dye))
                    failures += evaluate(
                        context,
                        "${fixture.entity}-restored-${fixture.dye.getName()}",
                        Case(fixture.dye.getName(), bit(fixture.dye), true),
                        baseline,
                        boatColored,
                        referenceBase,
                    )
                }
                check(failures.isEmpty()) { "Boat color failures:\n${failures.joinToString("\n")}" }
            } finally {
                applyMask(context, 0)
                context.runOnClient(FailableConsumer { it.options.fov().set(70) })
            }
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun evaluate(
        context: ClientGameTestContext,
        label: String,
        case: Case,
        baseline: BufferedImage,
        boatColored: List<Pair<Int, Int>>,
        referenceBase: List<Pair<Int, Int>>,
    ): List<String> {
        val frame = readScreenshot(takeScreenshot(context, "boat-color-$label"))
        val boatKept = boatColored.count { (x, y) -> retained(baseline, frame, x, y) }
        val boatGray = boatColored.count { (x, y) -> Rgb.fromArgb(frame.getRGB(x, y)).channelSpread <= GRAY_SPREAD }
        val refKept = referenceBase.count { (x, y) -> retained(baseline, frame, x, y) }
        fun sample(list: List<Pair<Int, Int>>) = list.getOrNull(list.size / 2)?.let { (x, y) ->
            "($x,$y):${Rgb.fromArgb(baseline.getRGB(x, y))}->${Rgb.fromArgb(frame.getRGB(x, y))}"
        }
        val evidence = "$label boatKept=$boatKept/${boatColored.size} boatGray=$boatGray " +
            "refKept=$refKept/${referenceBase.size} boat=${sample(boatColored)} ref=${sample(referenceBase)}"
        println("ColorProgress boat evidence: $evidence")
        val problems = mutableListOf<String>()
        if (case.boatColored && boatKept < boatColored.size * 0.9) problems += "boat lost color: $evidence"
        if (!case.boatColored && boatKept > boatColored.size * 0.1) problems += "boat not gray: $evidence"
        val refShouldKeep = case.mask and bit(DyeColor.YELLOW) != 0
        if (refShouldKeep && refKept < referenceBase.size * 0.9) problems += "reference lost color: $evidence"
        if (!refShouldKeep && refKept > referenceBase.size * 0.1) problems += "reference not gray: $evidence"
        return problems
    }

    private fun setOverride(context: ClientGameTestContext, server: TestServerContext, item: Identifier, color: DyeColor?) {
        val before = context.computeOnClient(FailableFunction { IrisReloader.reloadCount })
        server.runOnServer(
            FailableConsumer { server ->
                if (color != null) ColorOverrides.set(item, color) else ColorOverrides.remove(item)
                ColorAssignmentSync.broadcast(server)
            },
        )
        context.waitTick()
        try {
            context.waitFor(
                Predicate<Minecraft> { IrisReloader.reloadCount > before && IrisReloader.isIdle },
                SHADER_STATE_TIMEOUT_TICKS,
            )
        } catch (cause: AssertionError) {
            throw AssertionError("Boat override reload for $item=$color did not happen", cause)
        }
        context.waitTicks(3)
    }

    private fun retained(baseline: BufferedImage, frame: BufferedImage, x: Int, y: Int): Boolean {
        val before = Rgb.fromArgb(baseline.getRGB(x, y))
        val after = Rgb.fromArgb(frame.getRGB(x, y))
        return after.channelSpread >= before.channelSpread * 0.5
    }

    private fun coloredPixels(image: BufferedImage, region: IntArray): List<Pair<Int, Int>> {
        val cx = image.width / 2
        val cy = image.height / 2
        val result = mutableListOf<Pair<Int, Int>>()
        for (y in cy + region[1] until cy + region[3]) {
            for (x in cx + region[0] until cx + region[2]) {
                if (x !in 0 until image.width || y !in 0 until image.height) continue
                if (Rgb.fromArgb(image.getRGB(x, y)).channelSpread >= COLORED) result += x to y
            }
        }
        return result
    }

    private data class Case(val name: String, val mask: Int, val boatColored: Boolean)

    private data class Fixture(val entity: String, val dye: DyeColor)

    private companion object {
        const val ALL_UNLOCKED = 65535
        const val COLORED = 24
        const val GRAY_SPREAD = 8
        const val MIN_BOAT_PIXELS = 300
        const val MIN_REFERENCE_PIXELS = 300

        // Offsets from the screen center: left, top, right, bottom.
        val BOAT_REGION = intArrayOf(-300, -75, 300, 175)
        val REFERENCE_REGION = intArrayOf(-360, -240, -150, -60)

        fun bit(vararg dyes: DyeColor) = dyes.fold(0) { acc, dye -> acc or (1 shl dye.ordinal) }

        val FIXTURES = listOf(
            Fixture("birch_boat", DyeColor.YELLOW),
            Fixture("bamboo_raft", DyeColor.YELLOW),
            // poplar_boat is curated gray; the other boats follow the yellow of the owner's assignments.
            Fixture("poplar_boat", DyeColor.GRAY),
            Fixture("birch_chest_boat", DyeColor.YELLOW),
        )
    }
}
