package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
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
import java.awt.Color
import java.awt.image.BufferedImage

/** GH#42: chicken feathers and red wattles must follow their own color ownership. */
class ChickenVariantClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    val source = server.createCommandSourceStack()
                    server.commands.performPrefixedCommand(source, "time set noon")
                    server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    // Freshly loaded room edges can still have dark skylight; measure coat ownership, not lighting arrival.
                    player.addEffect(MobEffectInstance(MobEffects.NIGHT_VISION, -1, 0, true, false, false))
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
                            "summon minecraft:chicken ${origin + 0.5} 65 0.5 " +
                                "{variant:\"minecraft:${fixture.variant}\",Age:${if (fixture.baby) -24000 else 0}," +
                                "NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f]}",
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
                                65.0,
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
                    context.waitTicks(5)
                    context.input.lookAt(BlockPos(origin, 65, 0))
                    world.connection.waitForChunksRender()
                    setShaderState(context, 65535)
                    waitForSceneCompiledAndVisible(context, BlockPos(origin, 65, 0))
                    val prefix = "chicken-${fixture.variant}${if (fixture.baby) "-baby" else ""}"
                    val baseline = readScreenshot(takeScreenshot(context, "$prefix-baseline"))
                    val body = samples(baseline, fixture.variant)
                    val wattle = if (fixture.baby) emptyList() else samples(baseline, "red")
                    println("Chicken fixture $prefix body=${body.size} wattle=${wattle.size}")
                    check(body.size >= if (fixture.baby) 8 else 20) { "$prefix body not visible: ${body.size}" }
                    if (!fixture.baby) check(wattle.size >= 6) { "$prefix wattle not visible: ${wattle.size}" }
                    for ((name, dye) in MASKS) {
                        applyMask(context, if (dye == null) 0 else 1 shl dye.ordinal)
                        val frame = readScreenshot(takeScreenshot(context, "$prefix-$name"))
                        fun checkGroup(group: String, pixels: List<Sample>, restored: Boolean) {
                            if (pixels.isEmpty()) return
                            val passed = pixels.count { sample ->
                                val now = Rgb.fromArgb(frame.getRGB(sample.x, sample.y))
                                if (restored) now.maxChannelDifference(sample.rgb) <= 16 else now.channelSpread <= 8
                            }
                            val sample = pixels[pixels.size / 2]
                            val now = Rgb.fromArgb(frame.getRGB(sample.x, sample.y))
                            val evidence = "$prefix $group mask=$name restored=$restored passed=$passed/${pixels.size} " +
                                "RGB=${sample.rgb}->$now"
                            println("ColorProgress chicken variant evidence: $evidence")
                            if (passed < pixels.size * 9 / 10) failures += evidence
                        }
                        checkGroup("body", body, dye == if (fixture.variant == "warm") DyeColor.ORANGE else DyeColor.PURPLE)
                        if (!fixture.baby) checkGroup("wattle", wattle, dye == DyeColor.RED)
                    }
                }
                check(failures.isEmpty()) { "Chicken color ownership failures:\n${failures.joinToString("\n")}" }
            } finally {
                applyMask(context, 0)
                context.runOnClient(FailableConsumer { it.options.fov().set(70) })
            }
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun samples(image: BufferedImage, part: String): List<Sample> {
        val result = mutableListOf<Sample>()
        val cx = image.width / 2
        val cy = image.height / 2
        for (y in cy - 100 until cy + 100 step 2) {
            for (x in cx - 100 until cx + 100 step 2) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                val hsv = Color.RGBtoHSB(rgb.red, rgb.green, rgb.blue, null)
                val hue = hsv[0] * 360f
                val sat = hsv[1]
                val selected = when (part) {
                    "warm" -> hue in 8f..55f && sat >= 0.3f
                    "cold" -> hue in 230f..310f && sat in 0.10f..0.38f
                    "red" -> (hue <= 7f || hue >= 350f) && sat >= 0.78f
                    else -> false
                }
                if (selected && rgb.channelSpread >= 12) result += Sample(x, y, rgb)
            }
        }
        return result.take(240)
    }

    private data class Fixture(val variant: String, val baby: Boolean = false)
    private data class Sample(val x: Int, val y: Int, val rgb: Rgb)

    private companion object {
        val FIXTURES = listOf(Fixture("warm"), Fixture("cold"), Fixture("warm", true), Fixture("cold", true))
        val MASKS = listOf(
            "locked" to null,
            "orange" to DyeColor.ORANGE,
            "gray" to DyeColor.GRAY,
            "red" to DyeColor.RED,
            "brown" to DyeColor.BROWN,
            "pink" to DyeColor.PINK,
            "purple" to DyeColor.PURPLE,
            "black" to DyeColor.BLACK,
        )
    }
}
