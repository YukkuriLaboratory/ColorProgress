package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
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
import net.yukulab.colorprogress.support.ClientShaderTestSupport.withFrozenTicks
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

/**
 * Squids and cold-variant chickens showed blue while BLUE (and LIGHT_BLUE) were locked, with only
 * BROWN, GRAY, LIGHT_GRAY, YELLOW and WHITE unlocked. The pale blue-gray squid texels and the
 * purple-gray cold chicken feathers were claimed by the unlocked GRAY dye and kept their blue tint.
 */
class EntityBlueLeakClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val source = server.createCommandSourceStack()
                    server.commands.performPrefixedCommand(source, "time set noon")
                    server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                    world.connection.serverPlayer.setGameMode(GameType.SPECTATOR)
                    for ((index, fixture) in FIXTURES.withIndex()) {
                        val origin = index * 16
                        val white = Blocks.CONCRETE.white().defaultBlockState()
                        for (x in origin - 6..origin + 6) {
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
                        server.commands.performPrefixedCommand(
                            source,
                            "summon minecraft:${fixture.type} ${origin + 0.5} ${fixture.y} 0.5 " +
                                "{${fixture.nbt}${if (fixture.baby) "Age:-24000," else ""}" +
                                "NoAI:1b,Silent:1b,NoGravity:1b,PersistenceRequired:1b,Rotation:[180f,0f]}",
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
                    world.server.runOnServer(
                        FailableConsumer { server ->
                            world.connection.serverPlayer.teleportTo(
                                server.overworld(),
                                origin + 0.5,
                                fixture.y,
                                if (fixture.baby) -1.7 else -2.6,
                                emptySet(),
                                0f,
                                0f,
                                false,
                            )
                        },
                    )
                    context.waitTick()
                    world.connection.waitForClientboundPackets()
                    context.input.lookAt(BlockPos(origin, fixture.y.toInt(), 0))
                    world.connection.waitForChunksRender()
                    setShaderState(context, ALL_UNLOCKED, enableShaders = false)
                    waitForSceneCompiledAndVisible(context, BlockPos(origin, 65, 0))
                    withFrozenTicks(context, { frozen ->
                        world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(frozen) })
                    }) {
                        val prefix = fixture.name
                        val baseline = readScreenshot(takeScreenshot(context, "entity-blue-$prefix-baseline"))
                        setShaderState(context, ALL_UNLOCKED)
                        // Vex wing/weapon edge pixels include nearly-neutral vanilla shading;
                        // only its clearly blue body is part of this ownership regression.
                        val baselineBlue = blueTinted(baseline, if (fixture.type == "vex") 16 else BLUE_TINT)
                        println(
                            "ColorProgress entity blue evidence: $prefix baseline blueTinted=${baselineBlue.size} " +
                                "example=${baselineBlue.getOrNull(baselineBlue.size / 2)}",
                        )
                        check(baselineBlue.size >= fixture.minBlue) {
                            "$prefix baseline has too few blue-tinted pixels: ${baselineBlue.size}"
                        }
                        for ((maskName, mask, blueAllowed) in MASKS) {
                            applyMask(context, mask)
                            val frame = readScreenshot(takeScreenshot(context, "entity-blue-$prefix-$maskName"))
                            val leaked = blueTinted(frame)
                            val restored = baselineBlue.filter { (x, y) ->
                                val before = Rgb.fromArgb(baseline.getRGB(x, y))
                                val after = Rgb.fromArgb(frame.getRGB(x, y))
                                after.blue - after.red >= (before.blue - before.red) * 0.5
                            }
                            val center = baselineBlue.filter { (x, y) ->
                                kotlin.math.abs(x - baseline.width / 2) < 40 && kotlin.math.abs(y - baseline.height / 2) < 40
                            }
                            val restoredCoordinates = restored.toHashSet()
                            val centerRestored = center.count { it in restoredCoordinates }
                            check(center.size >= 20) { "$prefix missing body-center evidence: ${center.size}" }
                            val examples = baselineBlue.filterIndexed { i, _ -> i % maxOf(1, baselineBlue.size / 5) == 0 }
                                .take(5).map { (x, y) ->
                                    "($x,$y):${Rgb.fromArgb(baseline.getRGB(x, y))}->${Rgb.fromArgb(frame.getRGB(x, y))}"
                                }
                            val evidence = "$prefix mask=$maskName blueTinted=${leaked.size}/${baselineBlue.size} " +
                                "restored=${restored.size} center=$centerRestored/${center.size} RGB=$examples"
                            println("ColorProgress entity blue evidence: $evidence")
                            if (blueAllowed(fixture)) {
                                // Covers the body center as well as edges: suppressing gray's weight left a gray hole here.
                                if (restored.size < baselineBlue.size * 0.9 || centerRestored < center.size * 0.9) {
                                    failures += "not restored: $evidence"
                                }
                            } else if (leaked.size > baselineBlue.size / 20) {
                                failures += "blue leaked: $evidence"
                            }
                        }
                        applyMask(context, ALL_UNLOCKED)
                    }
                }
                check(failures.isEmpty()) { "Entity blue leak failures:\n${failures.joinToString("\n")}" }
            } finally {
                applyMask(context, 0)
                context.runOnClient(FailableConsumer { it.options.fov().set(70) })
            }
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    /** Pixels in the central entity region whose blue channel clearly exceeds red (the "blue" the user sees). */
    private fun blueTinted(image: BufferedImage, minimumTint: Int = BLUE_TINT): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        val cx = image.width / 2
        val cy = image.height / 2
        for (y in cy - 120 until cy + 120) {
            for (x in cx - 120 until cx + 120) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                if (rgb.blue - rgb.red >= minimumTint && rgb.blue >= rgb.green) result += x to y
            }
        }
        return result
    }

    private data class Fixture(
        val name: String,
        val type: String,
        val nbt: String = "",
        val baby: Boolean = false,
        val y: Double = 65.0,
        val minBlue: Int,
    )

    private data class MaskCase(val name: String, val mask: Int, val blueAllowed: (Fixture) -> Boolean)

    private companion object {
        const val ALL_UNLOCKED = 65535
        const val BLUE_TINT = 8

        fun bit(vararg dyes: DyeColor) = dyes.fold(0) { acc, dye -> acc or (1 shl dye.ordinal) }

        val FIXTURES = listOf(
            Fixture("squid", "squid", y = 66.0, minBlue = 300),
            Fixture("squid-baby", "squid", baby = true, y = 66.0, minBlue = 100),
            Fixture("chicken-cold", "chicken", "variant:\"minecraft:cold\",", minBlue = 100),
            Fixture("chicken-cold-baby", "chicken", "variant:\"minecraft:cold\",", baby = true, minBlue = 50),
            Fixture("vex", "vex", y = 66.0, minBlue = 100),
        )

        val REPORT_MASK = bit(DyeColor.BROWN, DyeColor.GRAY, DyeColor.LIGHT_GRAY, DyeColor.YELLOW, DyeColor.WHITE)
        val BLUE_MASK = bit(DyeColor.BLUE, DyeColor.LIGHT_BLUE, DyeColor.CYAN)

        val MASKS = listOf(
            MaskCase("locked", 0) { false },
            // The report: brown, gray, light gray, yellow, white unlocked; blue still locked.
            MaskCase(
                "report",
                bit(DyeColor.BROWN, DyeColor.GRAY, DyeColor.LIGHT_GRAY, DyeColor.YELLOW, DyeColor.WHITE),
            ) { false },
            MaskCase("report-owner", REPORT_MASK or BLUE_MASK) { f -> f.type != "chicken" },
            MaskCase("report-purple", REPORT_MASK or bit(DyeColor.PURPLE)) { f -> f.type == "chicken" },
            MaskCase("all", ALL_UNLOCKED) { true },
            MaskCase("blue", bit(DyeColor.BLUE, DyeColor.LIGHT_BLUE, DyeColor.CYAN)) { f -> f.type != "chicken" },
            MaskCase("purple", bit(DyeColor.PURPLE)) { f -> f.type == "chicken" },
        )
    }
}
