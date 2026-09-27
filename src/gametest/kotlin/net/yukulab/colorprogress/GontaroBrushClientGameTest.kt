package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.BlockPos
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBrushEntity
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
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
                    player.teleportTo(arena, 8.0, 12.0, -20.0, emptySet(), 0f, 0f, false)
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
            context.input.lookAt(BlockPos(8, 10, 8))
            world.connection.waitForChunksRender()
            context.waitFor(
                Predicate { client -> client.level?.entitiesForRendering()?.any { it.uuid == brushUuid } == true },
            )
            val failures = mutableListOf<String>()
            try {
                val idle = readScreenshot(takeScreenshot(context, "gontaro-brush-idle"))
                try {
                    assertRainbow(idle)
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
