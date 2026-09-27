package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.BeetrootBlock
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.DoublePlantBlock
import net.minecraft.world.level.block.PitcherCropBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf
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
 * Regression for GH#23 / Linear TASK-2: plural crop block IDs
 * (minecraft:beetroots, carrots, potatoes, torchflower_crop, pitcher_crop)
 * must be color-owned via CuratedColorMap, restoring both the young (age 0)
 * and fully grown (max age) stages when their dye is unlocked, while an
 * unrelated dye keeps them gray.
 */
class PluralCropBlockColorClientGameTest : FabricClientGameTest {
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
            for (scene in scenes()) {
                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        val source = server.createCommandSourceStack()
                        server.commands.performPrefixedCommand(source, "time set noon")
                        server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                        server.commands.performPrefixedCommand(source, "gamerule minecraft:random_tick_speed 0")
                        buildScene(server.overworld(), scene)
                        // Prior scenes leave dropped item entities on the floor; clear them
                        // so each scene's pixels only capture its own crops.
                        server.overworld().allEntities
                            .filterIsInstance<net.minecraft.world.entity.item.ItemEntity>()
                            .forEach { it.discard() }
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
                    return readScreenshot(takeScreenshot(context, "gh23-${scene.name}-$label"))
                }
                setShaderState(context, 0, enableShaders = false)
                val sanity = capture("sanity")
                setShaderState(context, 0, enableShaders = true)
                val locked = capture("locked")
                applyMask(context, 1 shl scene.color.ordinal)
                val own = capture(scene.color.getName())
                val wrongColor = if (scene.color == DyeColor.RED) DyeColor.BROWN else DyeColor.RED
                applyMask(context, 1 shl wrongColor.ordinal)
                val wrong = capture("wrong-${wrongColor.getName()}")
                applyMask(context, 0)
                evaluate(scene, sanity, locked, own, wrong)?.let { failures += it }
            }
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { "GH#23 crop failures (${failures.size}):\n${failures.joinToString("\n")}" }
    }

    private fun buildScene(level: ServerLevel, scene: Scene) {
        val white = Blocks.CONCRETE.white().defaultBlockState()
        for (x in -5..5) {
            for (y in 64..70) {
                for (z in -5..5) {
                    val boundary = y == 64 || z == 5 || x == -5 || x == 5
                    level.setBlockAndUpdate(BlockPos(x, y, z), if (boundary) white else Blocks.AIR.defaultBlockState())
                }
            }
        }
        // One farmland strip carries both growth stages side by side: young (age 0)
        // at the left column, fully grown at the right column. States are placed at
        // the target age directly so vanilla random ticks cannot move them.
        for ((x, young) in listOf(-1 to true, 1 to false)) {
            level.setBlockAndUpdate(BlockPos(x, 64, 2), Blocks.FARMLAND.defaultBlockState())
            placeCrop(level, BlockPos(x, 65, 2), scene, young)
        }
        for (x in listOf(-1, 1)) {
            check(level.getBlockState(BlockPos(x, 65, 2)).block == scene.block) {
                "Fixture lost ${scene.name} before synchronization"
            }
        }
    }

    private fun placeCrop(level: ServerLevel, pos: BlockPos, scene: Scene, young: Boolean) {
        val state = scene.stateForAge(young)
        level.setBlockAndUpdate(pos, state)
        // A fully grown pitcher crop is a double plant; place its upper half.
        if (scene.name == "pitcher_crop" && !young) {
            level.setBlockAndUpdate(
                pos.above(),
                state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER),
            )
        }
    }

    private fun Scene.stateForAge(young: Boolean): BlockState = when (name) {
        "beetroots" -> Blocks.BEETROOTS.defaultBlockState().setValue(BeetrootBlock.AGE, if (young) 0 else BeetrootBlock.MAX_AGE)

        "carrots" -> Blocks.CARROTS.defaultBlockState().setValue(CropBlock.AGE, if (young) 0 else CropBlock.MAX_AGE)

        "potatoes" -> Blocks.POTATOES.defaultBlockState().setValue(CropBlock.AGE, if (young) 0 else CropBlock.MAX_AGE)

        "torchflower_crop" -> Blocks.TORCHFLOWER_CROP.defaultBlockState().setValue(
            net.minecraft.world.level.block.TorchflowerCropBlock.AGE,
            if (young) 0 else net.minecraft.world.level.block.TorchflowerCropBlock.MAX_AGE,
        )

        "pitcher_crop" -> Blocks.PITCHER_CROP.defaultBlockState().setValue(PitcherCropBlock.AGE, if (young) 0 else PitcherCropBlock.MAX_AGE)

        else -> error("Unknown crop scene $name")
    }

    @Suppress("USELESS_CAST")
    private fun Scene.cropBlock(): net.minecraft.world.level.block.Block = when (name) {
        "beetroots" -> Blocks.BEETROOTS
        "carrots" -> Blocks.CARROTS
        "potatoes" -> Blocks.POTATOES
        "torchflower_crop" -> Blocks.TORCHFLOWER_CROP
        "pitcher_crop" -> Blocks.PITCHER_CROP
        else -> error("Unknown crop scene $name")
    }

    private val Scene.block: net.minecraft.world.level.block.Block get() = cropBlock()

    private fun evaluate(scene: Scene, sanity: BufferedImage, locked: BufferedImage, own: BufferedImage, wrong: BufferedImage): String? {
        check(listOf(locked, own, wrong).all { it.width == sanity.width && it.height == sanity.height })
        val evidence = mutableListOf<PixelEvidence>()
        val lockedEvidence = mutableListOf<PixelEvidence>()
        val leakEvidence = mutableListOf<PixelEvidence>()
        var gray = 0
        var restored = 0
        for (y in sanity.height / 3 until sanity.height * 7 / 8 step SAMPLE_STEP) {
            for (x in sanity.width * 3 / 10 until sanity.width * 7 / 10 step SAMPLE_STEP) {
                val original = Rgb.fromArgb(sanity.getRGB(x, y))
                // Farmland brown (r>g>b with moderate spread) surrounds the crops; sampling
                // it would count dye-leaks from the brown control that are correct behavior.
                // Crop pixels are either strongly red (beetroot), green (leaves) or cyan
                // (pitcher), so exclude the brown ramp entirely.
                if (original.channelSpread <= GRAYSCALE_TOLERANCE + 10) continue
                if (original.red > original.green && original.green > original.blue) continue
                val before = Rgb.fromArgb(locked.getRGB(x, y))
                val after = Rgb.fromArgb(own.getRGB(x, y))
                val other = Rgb.fromArgb(wrong.getRGB(x, y))
                evidence += PixelEvidence(x, y, original, after)
                lockedEvidence += PixelEvidence(x, y, original, before)
                if (before.channelSpread <= GRAYSCALE_TOLERANCE) gray++
                if (after.maxChannelDifference(original) <= RESTORED_MAX_DIFF) restored++
                if (other.channelSpread > GRAYSCALE_TOLERANCE) leakEvidence += PixelEvidence(x, y, original, other)
            }
        }
        val restoration = evidence.size >= MIN_PIXELS && restored >= evidence.size * 0.9
        val pass = restoration && gray >= evidence.size * 0.9 && leakEvidence.isEmpty()
        val summary = "${scene.name} ${if (pass) "PASS" else "FAIL"}: PixelEvidence count=${evidence.size}, " +
            "gray=$gray, restored=$restored, wrongLeaks=${leakEvidence.size}, own=${scene.color}"
        println("ColorProgress gh23 $summary; RGB=${evidence.take(3)}; locked=${lockedEvidence.take(3)}; leaks=${leakEvidence.take(3)}")
        return if (pass) null else summary
    }

    private fun scenes(): List<Scene> = listOf(
        Scene("beetroots", DyeColor.RED),
        Scene("carrots", DyeColor.ORANGE),
        Scene("potatoes", DyeColor.YELLOW),
        Scene("torchflower_crop", DyeColor.ORANGE),
        Scene("pitcher_crop", DyeColor.CYAN),
    )

    private data class Scene(val name: String, val color: DyeColor)

    companion object {
        private const val SAMPLE_STEP = 4
        private const val GRAYSCALE_TOLERANCE = 12
        private const val RESTORED_MAX_DIFF = 8
        private const val MIN_PIXELS = 8
    }
}
