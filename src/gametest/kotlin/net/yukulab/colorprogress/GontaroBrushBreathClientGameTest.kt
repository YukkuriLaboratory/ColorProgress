package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.BlockPos
import net.minecraft.world.level.GameType
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBreathEntity
import net.yukulab.colorprogress.boss.GontaroBrushEntity
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.util.UUID
import java.util.function.Predicate

/** The breath must come from the orbiting brush tip rather than the giant fox mouth. */
class GontaroBrushBreathClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { world ->
            lateinit var boss: GontaroEntity
            lateinit var brushUuid: UUID
            lateinit var cameraTarget: BlockPos
            world.server.runOnServer(
                FailableConsumer { server ->
                    // The controller creates the boss and its brush as soon as the content is visible.
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    val state = BossFightState.get(server)
                    state.bossContentUnlocked = true
                    BossFightController.tick(server)
                    boss = arena.allEntities.filterIsInstance<GontaroEntity>().single()
                    brushUuid = arena.allEntities.filterIsInstance<GontaroBrushEntity>().single().uuid
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.SURVIVAL)
                    player.teleportTo(arena, boss.x, boss.y + 11.0, boss.z - 14.0, emptySet(), 0f, 0f, false)
                    cameraTarget = BlockPos.containing(boss.x, boss.y + 9.0, boss.z)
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
            var brushDistance = 0.0
            var mouthDistance = 0.0
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    val state = BossFightState.get(server)
                    // Freeze only the encounter bookkeeping (awaitingReentry): the volley below is manual.
                    state.fightActive = true
                    state.awaitingReentry = true
                    state.currentPhase = BossPhase.GREEN.number
                    boss.setPhase(BossPhase.GREEN.number)
                    val brush = arena.allEntities.filterIsInstance<GontaroBrushEntity>().single()
                    val breath = checkNotNull(boss.fireBreathAt(world.connection.serverPlayer)) {
                        "Survival player must receive a GREEN breath"
                    }
                    brushDistance = breath.position().distanceTo(brush.position())
                    mouthDistance = breath.position().distanceTo(net.minecraft.world.phys.Vec3(boss.x, boss.eyeY, boss.z))
                    breath.discard()
                },
            )
            check(brushDistance < 0.5) { "Breath must start at the brush: distance=$brushDistance" }
            check(mouthDistance > 2.0) { "Breath must not start at the fox mouth: distance=$mouthDistance" }
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    val brush = arena.allEntities.filterIsInstance<GontaroBrushEntity>().single()
                    boss.fireBreathAt(world.connection.serverPlayer)
                        ?: error("Second volley for the rendered screenshot")
                    check(arena.allEntities.count { it is GontaroBreathEntity } == 1) { "One in-flight breath expected" }
                },
            )
            context.waitTicks(2)
            world.connection.waitForClientboundPackets()
            val image = readScreenshot(takeScreenshot(context, "gontaro-brush-breath-green"))
            val evidence = (0 until image.width).flatMap { x -> (0 until image.height).map { y -> x to y } }
                .mapNotNull { (x, y) ->
                    val rgb = Rgb.fromArgb(image.getRGB(x, y))
                    if (rgb.green > rgb.red + 8 && rgb.green > rgb.blue + 15) "($x,$y):$rgb" else null
                }
            println("Gontaro brush breath: greenPixels=${evidence.size}, evidence=${evidence.take(8).joinToString(" ")}")
            check(evidence.size >= 20) { "Phase-colored breath from the brush is missing from the screenshot" }
            world.server.runOnServer(
                FailableConsumer { server ->
                    // Lock the controller out so the pre-fight boss cannot respawn a brush.
                    val state = BossFightState.get(server)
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
    }
}
