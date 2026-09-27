package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CropBlock
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelEvidence
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

/**
 * GH#22 / Linear TASK-3: wheat stays color-owned by the curated YELLOW id
 * (block.20004) at every growth stage. With yellow locked both stages gray,
 * yellow alone restores both textures, and green/lime unlocks keep both gray.
 */
class WheatStageConsistencyClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { singleplayer ->
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(30)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val source = server.createCommandSourceStack()
                    server.commands.performPrefixedCommand(source, "time set noon")
                    server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                    server.commands.performPrefixedCommand(source, "gamerule minecraft:random_tick_speed 0")
                    buildScene(server.overworld())
                    val player = singleplayer.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(server.overworld(), 0.5, 65.8, -2.5, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            context.input.lookAt(BlockPos(0, 65, 2))
            singleplayer.connection.waitForChunksRender()
            context.waitTicks(20)
            fun capture(label: String): BufferedImage {
                singleplayer.connection.waitForChunksRender(false)
                waitForSceneCompiledAndVisible(context, BlockPos(0, 65, 2))
                context.runOnClient(FailableConsumer { it.particleEngine.clearParticles() })
                return readScreenshot(takeScreenshot(context, "gh22-wheat-$label"))
            }
            setShaderState(context, 0, enableShaders = false)
            val sanity = capture("sanity")
            setShaderState(context, 0, enableShaders = true)
            val locked = capture("locked")
            applyMask(context, 1 shl DyeColor.YELLOW.ordinal)
            val yellow = capture("yellow")
            applyMask(context, (1 shl DyeColor.GREEN.ordinal) or (1 shl DyeColor.LIME.ordinal))
            val green = capture("green-lime")
            applyMask(context, 0)
            evaluate(sanity, locked, yellow, green)?.let { failures += it }
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { "GH#22 wheat failures (${failures.size}):\n${failures.joinToString("\n")}" }
    }

    private fun buildScene(level: ServerLevel) {
        val white = Blocks.CONCRETE.white().defaultBlockState()
        for (x in -5..5) {
            for (y in 64..70) {
                for (z in -5..5) {
                    val boundary = y == 64 || z == 5 || x == -5 || x == 5
                    level.setBlockAndUpdate(BlockPos(x, y, z), if (boundary) white else Blocks.AIR.defaultBlockState())
                }
            }
        }
        // Young (age 0) on the left column, fully grown (age 7) on the right,
        // side by side in one frame. States are placed at the target age directly
        // so vanilla random ticks cannot move them.
        for ((x, young) in listOf(-1 to true, 1 to false)) {
            level.setBlockAndUpdate(BlockPos(x, 64, 2), Blocks.FARMLAND.defaultBlockState())
            level.setBlockAndUpdate(
                BlockPos(x, 65, 2),
                Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, if (young) 0 else CropBlock.MAX_AGE),
            )
        }
        for (x in listOf(-1, 1)) {
            check(level.getBlockState(BlockPos(x, 65, 2)).block == Blocks.WHEAT) {
                "Fixture lost wheat before synchronization"
            }
        }
    }

    private fun evaluate(sanity: BufferedImage, locked: BufferedImage, yellow: BufferedImage, green: BufferedImage): String? {
        check(listOf(locked, yellow, green).all { it.width == sanity.width && it.height == sanity.height })
        val evidence = mutableListOf<PixelEvidence>()
        val greenLeaks = mutableListOf<PixelEvidence>()
        var gray = 0
        var restored = 0
        var stage0Samples = 0
        var stage0Restored = 0
        var stage0Gray = 0
        var stage0Leaks = 0
        var stage7Samples = 0
        var stage7Restored = 0
        var stage7Gray = 0
        var stage7Leaks = 0
        fun note(isStage0: Boolean, grayHit: Boolean, restoredHit: Boolean, leakHit: Boolean) {
            if (isStage0) {
                stage0Samples++
                if (grayHit) stage0Gray++
                if (restoredHit) stage0Restored++
                if (leakHit) stage0Leaks++
            } else {
                stage7Samples++
                if (grayHit) stage7Gray++
                if (restoredHit) stage7Restored++
                if (leakHit) stage7Leaks++
            }
            if (grayHit) gray++
            if (restoredHit) restored++
        }
        for (y in sanity.height / 3 until sanity.height * 7 / 8 step SAMPLE_STEP) {
            for (x in sanity.width * 3 / 10 until sanity.width * 7 / 10 step SAMPLE_STEP) {
                val original = Rgb.fromArgb(sanity.getRGB(x, y))
                // Farmland brown (r>g>b) surrounds both crops and its dye-leak is
                // correct brown behavior; crop textures are strongly green or golden.
                if (original.channelSpread <= GRAYSCALE_TOLERANCE + 16) continue
                if (original.red > original.green && original.green > original.blue) continue
                val before = Rgb.fromArgb(locked.getRGB(x, y))
                val after = Rgb.fromArgb(yellow.getRGB(x, y))
                val wrong = Rgb.fromArgb(green.getRGB(x, y))
                evidence += PixelEvidence(x, y, original, after)
                val isGrayLocked = before.channelSpread <= GRAYSCALE_TOLERANCE
                val isRestored = after.maxChannelDifference(original) <= RESTORED_MAX_DIFF
                val isLeak = wrong.channelSpread > GRAYSCALE_TOLERANCE
                if (isLeak) greenLeaks += PixelEvidence(x, y, original, wrong)
                note(isStage0 = x < sanity.width / 2, isGrayLocked, isRestored, isLeak)
            }
        }
        val restoration = evidence.size >= MIN_PIXELS && restored >= evidence.size * 0.9
        val pass = restoration && gray >= evidence.size * 0.9 && greenLeaks.isEmpty()
        val summary = "gh22-wheat ${if (pass) "PASS" else "FAIL"}: count=${evidence.size}, gray=$gray, " +
            "restored=$restored, leaks=${greenLeaks.size}" +
            ", stage0(samples=$stage0Samples, gray=$stage0Gray, restored=$stage0Restored, leaks=$stage0Leaks)" +
            ", stage7(samples=$stage7Samples, gray=$stage7Gray, restored=$stage7Restored, leaks=$stage7Leaks)"
        println("ColorProgress $summary; RGB=${evidence.take(3)}; leaks=${greenLeaks.take(3)}")
        return if (pass) null else summary
    }

    private companion object {
        private const val SAMPLE_STEP = 4
        private const val GRAYSCALE_TOLERANCE = 12
        private const val RESTORED_MAX_DIFF = 8
        private const val MIN_PIXELS = 8
    }
}
