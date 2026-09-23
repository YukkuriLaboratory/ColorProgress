package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.levelgen.presets.WorldPresets
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.ClientBossState
import net.yukulab.colorprogress.bossdim.BossArenaGeometry
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.network.UnlockSync
import net.yukulab.colorprogress.state.ColorProgressState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.SHADER_STATE_TIMEOUT_TICKS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForShaderState
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.util.function.Predicate
import kotlin.math.abs

class BossSkyClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        // A flat overworld sends a one-block void-darkness range to every dimension;
        // normal worlds use 32 blocks, which includes the arena's actual floor.
        context.worldBuilder().adjustSettings { settings ->
            val normal = settings.settings.worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)
            settings.setWorldType(WorldCreationUiState.WorldTypeEntry(normal))
        }.create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val progress = ColorProgressState.get(server)
                    DyeColor.entries.forEach(progress::unlock)
                    UnlockSync.broadcast(server, progress.unlockedMask(), progress.counts())
                },
            )
            world.connection.waitForClientboundPackets()
            waitForShaderState(context, expectedMask = 65535)
            world.server.runOnServer(
                FailableConsumer { server ->
                    server.commands.performPrefixedCommand(server.createCommandSourceStack(), "colorprogress grayscale on")
                },
            )
            world.connection.waitForClientboundPackets()
            waitForShaderState(context, expectedMask = 0)
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = checkNotNull(server.getLevel(ModBossDimension.KEY))
                    val state = BossFightState.get(server)
                    state.fightActive = true
                    state.currentPhase = 1
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.CREATIVE)
                    for (x in -3..3) {
                        for (z in -6..4) {
                            level.setBlockAndUpdate(
                                BlockPos(x, BossArenaGeometry.FLOOR_Y, z),
                                Blocks.STONE.defaultBlockState(),
                            )
                        }
                        for (y in arenaY..arenaY + 3) {
                            level.setBlockAndUpdate(
                                BlockPos(x, y, 2),
                                Blocks.WOOL.pick(DyeColor.RED).defaultBlockState(),
                            )
                        }
                    }
                    player.inventory.setItem(0, ItemStack(Items.WOOL.pick(DyeColor.RED)))
                    player.inventory.setSelectedSlot(1)
                    player.teleportTo(level, 0.5, arenaY.toDouble(), -4.5, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.guiScale().set(1)
                    client.resizeGui()
                    client.options.bobView().set(false)
                    client.options.fov().set(70)
                },
            )
            context.input.lookAt(BlockPos(0, arenaY + 2, 2))
            world.connection.waitForChunksRender()
            context.runOnClient(
                FailableConsumer { client ->
                    check(ClientUnlockState.unlockedMask == 65535 && ClientUnlockState.grayscaleForced)
                    check(client.level!!.levelData.voidDarknessOnsetRange() == 32f)
                    check(abs(client.player!!.y - arenaY) <= 0.1)
                    println("Boss sky regression: y=${client.player!!.y}, voidRange=32, trueMask=65535, forced=true")
                },
            )
            setIrisShadersEnabled(context, false)
            waitForSceneCompiledAndVisible(context, BlockPos(0, arenaY + 2, 2))
            val baseline = readScreenshot(takeScreenshot(context, "boss-arena-vanilla"))
            assertSky(baseline, BossPhase.GREEN)
            setIrisShadersEnabled(context, true)
            world.connection.waitForChunksRender(false)
            waitForSceneCompiledAndVisible(context, BlockPos(0, arenaY + 2, 2))
            val locked = readScreenshot(takeScreenshot(context, "boss-arena-all-locked"))
            assertRed(baseline, locked, false)
            assertRed(baseline, locked, true)
            assertSky(locked, BossPhase.GREEN)
            val reloads = IrisReloader.reloadCount
            println("Boss sky phase sweep: IrisReloader.reloadCount before=$reloads")
            for (phase in BossPhase.entries.drop(1)) {
                world.server.runOnServer(FailableConsumer { server -> BossFightState.get(server).currentPhase = phase.number })
                context.waitTicks(5)
                world.connection.waitForClientboundPackets()
                context.runOnClient(
                    FailableConsumer {
                        check(ClientBossState.phase == phase.number)
                        check(IrisReloader.reloadCount == reloads) { "Phase change reloaded Iris" }
                    },
                )
                assertSky(readScreenshot(takeScreenshot(context, "boss-sky-${phase.number}")), phase)
            }
            println("Boss sky phase sweep: IrisReloader.reloadCount after=${IrisReloader.reloadCount}")
            applyMask(context, 65535)
            waitForSceneCompiledAndVisible(context, BlockPos(0, arenaY + 2, 2))
            val unlocked = readScreenshot(takeScreenshot(context, "boss-arena-all-unlocked"))
            assertRed(locked, unlocked, false)
            assertRed(locked, unlocked, true)
            applyMask(context, 0)
            world.server.runOnServer(
                FailableConsumer { server ->
                    world.connection.serverPlayer.teleportTo(server.overworld(), 0.5, 125.0, -4.5, emptySet(), 0f, 0f, false)
                },
            )
            try {
                context.waitFor(
                    Predicate<Minecraft> { minecraft ->
                        val position = minecraft.player?.position()
                        minecraft.level?.dimension() == Level.OVERWORLD && position != null &&
                            abs(position.x - 0.5) <= 0.1 &&
                            abs(position.y - 125.0) <= 0.1 &&
                            abs(position.z - -4.5) <= 0.1
                    },
                    SHADER_STATE_TIMEOUT_TICKS,
                )
            } catch (cause: AssertionError) {
                throw AssertionError(
                    "Boss arena exit timed out after ${SHADER_STATE_TIMEOUT_TICKS}t: expected OVERWORLD at (0.5, 125.0, -4.5)",
                    cause,
                )
            }
            world.connection.waitForClientboundPackets()
            context.waitFor(Predicate { it.gui.screen() == null }, SHADER_STATE_TIMEOUT_TICKS)
            world.connection.waitForChunksRender(false)
            context.waitTicks(3)
            val exited = readScreenshot(takeScreenshot(context, "boss-arena-exit"))
            val samples = redSamples(locked, true)
            val gray = samples.count { (x, y) -> Rgb.fromArgb(exited.getRGB(x, y)).channelSpread <= 8 }
            println("Boss arena exit HUD: samples=${samples.size}, grayscale=$gray")
            check(gray >= samples.size * 0.9) { "Grayscale did not resume after leaving arena" }
        }
    }

    private val arenaY = BossArenaGeometry.MIN_ENTITY_Y.toInt()

    private fun assertSky(image: BufferedImage, phase: BossPhase) {
        val expected = Rgb.fromArgb(phase.skyTintColor)
        val samples = (1..9).map { x -> Rgb.fromArgb(image.getRGB(image.width * x / 10, image.height / 10)) }
        println("Boss sky phase=${phase.number}: expected=$expected, RGB=$samples")
        check(samples.all { it.maxChannelDifference(expected) <= 16 }) { "Wrong phase sky: $samples, expected=$expected" }
    }

    private fun redSamples(image: BufferedImage, hud: Boolean): List<Pair<Int, Int>> {
        val xs = if (hud) (image.width / 2 - 88)..(image.width / 2 - 73) else image.width / 3..image.width * 2 / 3
        val ys = if (hud) (image.height - 19)..(image.height - 4) else image.height / 3..image.height * 2 / 3
        return xs.flatMap { x ->
            ys.mapNotNull { y ->
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                if (rgb.red - maxOf(rgb.green, rgb.blue) >= 30) x to y else null
            }
        }
    }

    private fun assertRed(before: BufferedImage, after: BufferedImage, hud: Boolean) {
        val samples = redSamples(before, hud)
        val retained = samples.count { (x, y) ->
            val rgb = Rgb.fromArgb(after.getRGB(x, y))
            rgb.red - maxOf(rgb.green, rgb.blue) >= 25
        }
        val examples = samples.take(8).map { (x, y) -> "($x,$y):${Rgb.fromArgb(before.getRGB(x, y))}->${Rgb.fromArgb(after.getRGB(x, y))}" }
        println("Boss arena hud=$hud: samples=${samples.size}, retained=$retained, RGB=$examples")
        check(samples.size >= 12 && retained >= samples.size * 0.9) { "Boss arena red was desaturated (hud=$hud)" }
    }
}
