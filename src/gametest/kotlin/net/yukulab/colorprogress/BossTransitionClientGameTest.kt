package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.world.level.GameType
import net.minecraft.world.level.levelgen.presets.WorldPresets
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.ClientBossState
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.network.BossPhaseSync
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.util.function.Predicate

class BossTransitionClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().adjustSettings { settings ->
            val normal = settings.settings.worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)
            settings.setWorldType(WorldCreationUiState.WorldTypeEntry(normal))
        }.create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    val state = BossFightState.get(server)
                    state.currentPhase = 1
                    // Keep the scene and transition timer stationary while taking evidence.
                    server.tickRateManager().setFrozen(true)
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.CREATIVE)
                    player.teleportTo(arena, 0.5, 1.0, -8.5, emptySet(), 0f, -40f, false)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.bobView().set(false)
                },
            )
            context.input.lookAt(BlockPos(0, 30, 10))
            world.connection.waitForChunksRender()
            for (shaders in listOf(false, true)) {
                setIrisShadersEnabled(context, shaders)
                fun stage(phase: Int, elapsed: Int) {
                    world.server.runOnServer(
                        FailableConsumer { server ->
                            val state = BossFightState.get(server)
                            state.fightActive = true
                            state.currentPhase = phase
                            state.transitionStage = if (elapsed < 0) {
                                0
                            } else if (elapsed < BossFightController.SKY_REVEAL_TICKS) {
                                1
                            } else {
                                2
                            }
                            state.transitionStartTick = server.overworld().gameTime - elapsed.coerceAtLeast(0)
                            BossPhaseSync.broadcast(server, phase, 40f, elapsed)
                        },
                    )
                    world.connection.waitForClientboundPackets()
                    context.waitFor(Predicate { ClientBossState.phase == phase && ClientBossState.transitionTicks == elapsed })
                    context.waitTicks(3)
                }
                stage(1, -1)
                val before = readScreenshot(takeScreenshot(context, "boss-transition-$shaders-before"))
                stage(1, BossFightController.SKY_REVEAL_TICKS / 4)
                val inverted = readScreenshot(takeScreenshot(context, "boss-transition-$shaders-inverted"))
                stage(1, BossFightController.SKY_REVEAL_TICKS * 3 / 4)
                val fading = readScreenshot(takeScreenshot(context, "boss-transition-$shaders-fading"))
                stage(2, BossFightController.SKY_REVEAL_TICKS)
                val revealed = readScreenshot(takeScreenshot(context, "boss-transition-$shaders-revealed"))
                val samples = (1..9).map { before.width * it / 10 to before.height / 5 }
                val inversionCount = samples.count { (x, y) ->
                    val a = Rgb.fromArgb(before.getRGB(x, y))
                    val b = Rgb.fromArgb(inverted.getRGB(x, y))
                    b.maxChannelDifference(Rgb(255 - a.red, 255 - a.green, 255 - a.blue)) <= 8
                }
                val fadingCount = samples.count { (x, y) ->
                    Rgb.fromArgb(fading.getRGB(x, y)).maxChannelDifference(Rgb(128, 128, 128)) <= 8
                }
                val expected = Rgb.fromArgb(BossPhase.WHITE.skyTintColor)
                val revealedCount = samples.count { (x, y) -> Rgb.fromArgb(revealed.getRGB(x, y)).maxChannelDifference(expected) <= 16 }
                println(
                    "Boss transition shaders=$shaders inverted=$inversionCount/9 fading=$fadingCount/9 revealed=$revealedCount/9 " +
                        "RGB=" + samples.take(3).map { (x, y) ->
                            "($x,$y):${Rgb.fromArgb(
                                before.getRGB(x, y),
                            )}->${Rgb.fromArgb(inverted.getRGB(x, y))}->${Rgb.fromArgb(revealed.getRGB(x, y))}"
                        },
                )
                check(inversionCount == 9) { "Full scene was not inverted" }
                check(fadingCount == 9) { "Inversion did not dissolve" }
                check(revealedCount == 9) { "New phase sky did not emerge after the inversion" }
            }
            world.server.runOnServer(FailableConsumer { server -> server.tickRateManager().setFrozen(false) })
        }
        context.runOnClient(FailableConsumer { check(ClientBossState.transitionTicks == -1) })
    }
}
