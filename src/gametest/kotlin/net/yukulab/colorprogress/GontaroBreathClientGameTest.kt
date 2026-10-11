package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.core.BlockPos
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBreathEntity
import net.yukulab.colorprogress.registry.ModEntities
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer

class GontaroBreathClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    for (x in -3..3) {
                        for (z in -5..3) {
                            level.setBlockAndUpdate(BlockPos(x, 119, z), Blocks.STONE.defaultBlockState())
                            for (y in 120..125) level.setBlockAndUpdate(BlockPos(x, y, z), Blocks.AIR.defaultBlockState())
                        }
                    }
                    for (x in -3..3) {
                        for (y in 120..125) {
                            level.setBlockAndUpdate(BlockPos(x, y, 2), Blocks.QUARTZ_BLOCK.defaultBlockState())
                        }
                    }
                    val player = world.connection.serverPlayer
                    player.setGameMode(GameType.CREATIVE)
                    player.teleportTo(level, 0.5, 120.0, -3.5, emptySet(), 0f, 0f, false)
                    val breath = GontaroBreathEntity(ModEntities.GONTARO_BREATH, level)
                    breath.setPos(0.5, player.eyeY, 0.5)
                    breath.tickCount = -10000
                    breath.phase = BossPhase.GREEN
                    level.addFreshEntity(breath)
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 121, 0))
            world.connection.waitForChunksRender()
            setShaderState(context, 65535, false)
            for (phase in listOf(BossPhase.GREEN, BossPhase.MAGENTA)) {
                world.server.runOnServer(
                    FailableConsumer { server ->
                        server.overworld().allEntities.filterIsInstance<GontaroBreathEntity>().forEach { it.phase = phase }
                    },
                )
                context.waitTicks(5)
                world.connection.waitForClientboundPackets()
                val image = readScreenshot(takeScreenshot(context, "gontaro-breath-${phase.name.lowercase()}"))
                val pixels = (image.width / 3..image.width * 2 / 3).flatMap { x ->
                    (image.height / 3..image.height * 2 / 3).map { y -> Triple(x, y, Rgb.fromArgb(image.getRGB(x, y))) }
                }.filter {
                    if (phase == BossPhase.GREEN) {
                        it.third.green > it.third.red + 8 && it.third.green > it.third.blue + 15
                    } else {
                        it.third.red > it.third.green + 25 && it.third.blue > it.third.green + 15
                    }
                }
                val extentX = (pixels.maxOfOrNull { it.first } ?: 0) - (pixels.minOfOrNull { it.first } ?: 0)
                val extentY = (pixels.maxOfOrNull { it.second } ?: 0) - (pixels.minOfOrNull { it.second } ?: 0)
                println(
                    "Breath ${phase.name}: coloredPixels=${pixels.size}, extentX=$extentX, extentY=$extentY, " +
                        "RGB=${pixels.take(5).map { it.third }}",
                )
                check(pixels.size >= 20) { "Phase-colored breath missing from screenshot" }
                // GH#48: the breath sprite must be visible from afar (min 1/8 of screen height).
                check(maxOf(extentX, extentY) >= image.height / 8) {
                    "Breath sprite too small: extentX=$extentX, extentY=$extentY, image=${image.width}x${image.height}"
                }
            }
        }
    }
}
