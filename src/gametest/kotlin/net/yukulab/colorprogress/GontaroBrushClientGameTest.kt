package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.projectile.arrow.Arrow
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBrushEntity
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.util.UUID
import java.util.function.Predicate

/** The orbiting giant brush must show as rainbow before the fight and follow each phase color. */
class GontaroBrushClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { world ->
            lateinit var boss: GontaroEntity
            lateinit var brushUuid: UUID
            lateinit var cameraTarget: BlockPos
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    // The controller creates the boss and its brush the moment the content is visible.
                    val state = BossFightState.get(server)
                    state.bossContentUnlocked = true
                    BossFightController.tick(server)
                    boss = arena.allEntities.filterIsInstance<GontaroEntity>().single()
                    brushUuid = arena.allEntities.filterIsInstance<GontaroBrushEntity>().single().uuid
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.CREATIVE)
                    player.abilities.flying = true
                    player.onUpdateAbilities()
                    player.isNoGravity = true
                    player.teleportTo(arena, boss.x + 14.0, boss.y + 6.0, boss.z, emptySet(), 0f, 0f, false)
                    cameraTarget = BlockPos.containing(boss.x + GontaroBrushEntity.ORBIT_RADIUS, boss.y + 2.5, boss.z)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.renderDistance().set(5)
                    client.options.broadcastOptions()
                    client.options.guiScale().set(1)
                    client.resizeGui()
                    client.options.bobView().set(false)
                    client.options.fov().set(70)
                    if (!client.gui.hud.isHidden) client.gui.hud.toggle()
                },
            )
            context.input.lookAt(cameraTarget)
            world.connection.waitForChunksRender()
            context.waitFor(
                Predicate { client -> client.level?.entitiesForRendering()?.any { it.uuid == brushUuid } == true },
            )
            // Hold the faster orbit beside the fox, viewed from that same side to keep its long body clear.
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    val brush = arena.allEntities.filterIsInstance<GontaroBrushEntity>().single()
                    repeat(GontaroBrushEntity.ORBIT_PERIOD_TICKS) {
                        if (brush.x < boss.x + GontaroBrushEntity.ORBIT_RADIUS * 0.99) brush.tick()
                    }
                },
            )
            // Let tracked interpolation reach the new orbit position before stopping simulation.
            context.waitTicks(6)
            world.connection.waitForClientboundPackets()
            world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(true) })
            context.waitFor(Predicate { it.level?.tickRateManager()?.runsNormally() == false })
            context.runOnClient(
                FailableConsumer { client ->
                    val brush = checkNotNull(client.level?.entitiesForRendering()?.filterIsInstance<GontaroBrushEntity>()?.single())
                    println("Gontaro brush fixture: position=${brush.position()}, camera=${client.player?.position()}")
                },
            )
            val failures = mutableListOf<String>()
            try {
                setIrisShadersEnabled(context, false)
                val baseline = readScreenshot(takeScreenshot(context, "gontaro-brush-shaders-off"))
                assertRainbow(baseline)
                assertBrushTipPointsDown(baseline)
                setIrisShadersEnabled(context, true)
                world.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, cameraTarget)
                val idle = readScreenshot(takeScreenshot(context, "gontaro-brush-idle"))
                try {
                    assertRainbow(idle)
                    assertBrushTipPointsDown(idle)
                } catch (failure: IllegalStateException) {
                    failures += "rainbow: ${failure.message}"
                }
                for ((label, phase) in phaseCases) {
                    world.server.runOnServer(
                        FailableConsumer {
                            // Keep all controller behaviour frozen except the brush color update:
                            // entering re-entry warps the tick loop directly into brush bookkeeping.
                            val state = BossFightState.get(it)
                            state.fightActive = true
                            state.awaitingReentry = true
                            state.currentPhase = phase.number
                            boss.setPhase(phase.number)
                            val arena = checkNotNull(it.getLevel(ModBossDimension.KEY))
                            arena.allEntities.filterIsInstance<GontaroBrushEntity>().single().tick()
                        },
                    )
                    context.waitTicks(4)
                    world.connection.waitForClientboundPackets()
                    val image = readScreenshot(takeScreenshot(context, "gontaro-brush-${phase.dye.getName()}"))
                    try {
                        assertDominant(image, label)
                    } catch (failure: IllegalStateException) {
                        failures += "$label: ${failure.message}"
                    }
                }
                fun advanceBrush(ticks: Int) {
                    world.server.runOnServer(
                        FailableConsumer { server ->
                            val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                            val brush = arena.allEntities.filterIsInstance<GontaroBrushEntity>().single()
                            repeat(ticks) { brush.tick() }
                        },
                    )
                    context.waitTicks(6)
                    world.connection.waitForClientboundPackets()
                }
                val movingBefore = readScreenshot(takeScreenshot(context, "gontaro-brush-moving-before"))
                advanceBrush(10)
                val movingAfter = readScreenshot(takeScreenshot(context, "gontaro-brush-moving-after"))
                assertBrushMotion(movingBefore, movingAfter, moving = true)
                world.server.runOnServer(
                    FailableConsumer { server ->
                        val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                        val brush = arena.allEntities.filterIsInstance<GontaroBrushEntity>().single()
                        val arrow = Arrow(EntityTypes.ARROW, arena)
                        check(brush.hurtServer(arena, arena.damageSources().arrow(arrow, world.connection.serverPlayer), 1f))
                    },
                )
                // Let the hit particles fade before comparing the stationary brush itself.
                context.waitTicks(30)
                advanceBrush(10)
                val pausedBefore = readScreenshot(takeScreenshot(context, "gontaro-brush-paused-before"))
                advanceBrush(20)
                val pausedAfter = readScreenshot(takeScreenshot(context, "gontaro-brush-paused-after"))
                assertBrushMotion(pausedBefore, pausedAfter, moving = false)
                advanceBrush(200)
                val resumedBefore = readScreenshot(takeScreenshot(context, "gontaro-brush-resumed-before"))
                advanceBrush(10)
                val resumedAfter = readScreenshot(takeScreenshot(context, "gontaro-brush-resumed-after"))
                assertBrushMotion(resumedBefore, resumedAfter, moving = true)
            } finally {
                world.server.runOnServer(
                    FailableConsumer {
                        // Lock the controller out so the pre-fight boss cannot respawn a brush;
                        // the brush must still remove itself once its boss is gone.
                        val state = BossFightState.get(it)
                        state.fightActive = false
                        state.awaitingReentry = false
                        state.bossContentUnlocked = false
                        boss.discard()
                        it.tickRateManager().setFrozen(false)
                    },
                )
                context.waitTicks(6)
                world.connection.waitForClientboundPackets()
                context.runOnClient(
                    FailableConsumer { client ->
                        check(client.level?.entitiesForRendering()?.none { it is GontaroBrushEntity } == true) {
                            "Brush must disappear with the boss"
                        }
                    },
                )
                context.runOnClient(FailableConsumer { if (it.gui.hud.isHidden) it.gui.hud.toggle() })
            }
            check(failures.isEmpty()) { "Brush visual failures:\n${failures.joinToString("\n")}" }
        }
    }

    private fun assertBrushMotion(before: BufferedImage, after: BufferedImage, moving: Boolean) {
        var brushPixels = 0
        var changed = 0
        val evidence = StringBuilder()
        for (y in before.height / 4 until before.height * 3 / 4) {
            for (x in before.width / 4 until before.width * 3 / 4) {
                val rgb = Rgb.fromArgb(before.getRGB(x, y))
                // The red phase also colors the sky; isolate the brush's golden handle.
                if (!(
                        rgb.red > 60 && rgb.green > 50 && rgb.blue < minOf(rgb.red, rgb.green) * 0.6 &&
                            rgb.red < rgb.green * 1.75
                        )
                ) {
                    continue
                }
                brushPixels++
                val later = Rgb.fromArgb(after.getRGB(x, y))
                if (rgb.maxChannelDifference(later) > 12) changed++
                if (evidence.length < EVIDENCE_LIMIT) evidence.append("($x,$y):$rgb->$later ")
            }
        }
        println("Gontaro brush motion: moving=$moving, brushPixels=$brushPixels, changed=$changed, evidence=$evidence")
        check(brushPixels >= 40) { "Brush must be visible in motion evidence: pixels=$brushPixels" }
        if (moving) {
            check(changed >= brushPixels / 3) { "Active brush must visibly orbit: changed=$changed/$brushPixels" }
        } else {
            check(changed <= brushPixels / 10) { "Paused brush must visibly stop orbiting: changed=$changed/$brushPixels" }
        }
    }

    private fun assertRainbow(image: BufferedImage) {
        var redDominant = 0
        var greenDominant = 0
        var blueDominant = 0
        var colorful = 0
        val evidence = StringBuilder()
        for (y in image.height / 4 until image.height * 3 / 4) {
            for (x in image.width / 4 until image.width * 3 / 4) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                if (rgb.channelSpread >= 40) {
                    colorful++
                    if (evidence.length < EVIDENCE_LIMIT) evidence.append("($x,$y):$rgb ")
                }
                if (rgb.red > rgb.green + 25 && rgb.red > rgb.blue + 25) redDominant++
                if (rgb.green > rgb.red + 15 && rgb.green > rgb.blue + 15) greenDominant++
                if (rgb.blue > rgb.red + 25 && rgb.blue > rgb.green + 25) blueDominant++
            }
        }
        val categories = listOf(redDominant, greenDominant, blueDominant).count { it >= RAINBOW_CATEGORY_PIXELS }
        println("Gontaro brush rainbow: colorful=$colorful, red=$redDominant, green=$greenDominant, blue=$blueDominant, evidence=$evidence")
        check(colorful >= 20) { "Rainbow sprite is missing: colorful=$colorful" }
        check(categories >= 2) {
            "Rainbow sprite must show at least 2 distinct hues: red=$redDominant, green=$greenDominant, blue=$blueDominant"
        }
    }

    private fun assertBrushTipPointsDown(image: BufferedImage) {
        val tipPixels = mutableListOf<Pair<Int, Int>>()
        val handlePixels = mutableListOf<Pair<Int, Int>>()
        for (y in image.height / 4 until image.height * 3 / 4) {
            for (x in image.width / 4 until image.width * 3 / 4) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                if ((rgb.green > rgb.red + 15 && rgb.green > rgb.blue + 15) ||
                    (rgb.blue > rgb.red + 25 && rgb.blue > rgb.green + 25)
                ) {
                    tipPixels += x to y
                }
                if (rgb.red > 60 && rgb.green > 50 && rgb.blue < minOf(rgb.red, rgb.green) * 0.6 &&
                    rgb.red < rgb.green * 1.75
                ) {
                    handlePixels += x to y
                }
            }
        }
        check(tipPixels.size >= 3 && handlePixels.size >= 3) {
            "Brush orientation needs visible tip and handle pixels: tip=${tipPixels.size}, handle=${handlePixels.size}"
        }
        val tipY = tipPixels.map { it.second }.average()
        val handleY = handlePixels.map { it.second }.average()
        fun evidence(pixels: List<Pair<Int, Int>>) = pixels.take(4).joinToString { (x, y) ->
            "($x,$y):${Rgb.fromArgb(image.getRGB(x, y))}"
        }
        println(
            "Gontaro brush orientation: tip=${tipPixels.size} at y=$tipY, handle=${handlePixels.size} at y=$handleY, " +
                "tipRGB=${evidence(tipPixels)}, handleRGB=${evidence(handlePixels)}",
        )
        check(tipY >= handleY + 3.0) { "Brush tip must point below its handle: tipY=$tipY, handleY=$handleY" }
    }

    private fun assertDominant(image: BufferedImage, label: String) {
        var green = 0
        var red = 0
        val evidence = StringBuilder()
        for (y in image.height / 5 until image.height * 4 / 5) {
            for (x in image.width / 5 until image.width * 4 / 5) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                if (rgb.green > rgb.red + 15 && rgb.green > rgb.blue + 15) green++
                if (rgb.red > rgb.green + 25 && rgb.red > rgb.blue + 25) red++
                if (evidence.length < EVIDENCE_LIMIT) evidence.append("($x,$y):$rgb ")
            }
        }
        val matched = if (label == "red") red else green
        println("Gontaro brush $label: green=$green, red=$red, evidence=$evidence")
        check(matched >= REQUIRED_BRUSH_PIXELS) {
            "Expected $label-dominant pixels missing: matched=$matched < $REQUIRED_BRUSH_PIXELS"
        }
    }

    private val phaseCases = listOf("green" to BossPhase.GREEN, "red" to BossPhase.RED)

    private companion object {
        const val REQUIRED_BRUSH_PIXELS = 40
        const val RAINBOW_CATEGORY_PIXELS = 3
        const val EVIDENCE_LIMIT = 400
    }
}
