package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelEvidence
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.util.function.Predicate

class WallMountAndPlantColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { singleplayer ->
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(35)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                },
            )
            run {
                for (scene in scenes()) {
                    singleplayer.server.runOnServer(
                        FailableConsumer { server ->
                            val source = server.createCommandSourceStack()
                            server.commands.performPrefixedCommand(source, "time set noon")
                            server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                            server.commands.performPrefixedCommand(source, "gamerule minecraft:random_tick_speed 0")
                            buildScene(server.overworld(), scene)
                            server.commands.performPrefixedCommand(source, "kill @e[type=minecraft:item]")
                            val player = singleplayer.connection.serverPlayer
                            player.setGameMode(GameType.SPECTATOR)
                            player.teleportTo(server.overworld(), 0.5, 64.88, -3.5, emptySet(), 0f, 0f, false)
                        },
                    )
                    context.waitTick()
                    singleplayer.connection.waitForClientboundPackets()
                    context.input.lookAt(BlockPos(0, 66, 2))
                    singleplayer.connection.waitForChunksRender()
                    context.waitTicks(20)
                    fun capture(label: String): BufferedImage {
                        singleplayer.connection.waitForChunksRender(false)
                        waitForSceneCompiledAndVisible(context, BlockPos(0, 66, 2))
                        context.runOnClient(FailableConsumer { it.particleEngine.clearParticles() })
                        return readScreenshot(takeScreenshot(context, "issue1-${scene.name}-$label"))
                    }
                    // Kelp and water animate even with random_tick_speed=0. Freeze atlas ticks
                    // so every mask is compared against the same silhouette and water pixels.
                    val freezeAnimations = scene.name == "kelp"
                    try {
                        if (freezeAnimations) {
                            singleplayer.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(true) })
                            singleplayer.connection.waitForClientboundPackets()
                            context.waitFor(Predicate { it.level?.tickRateManager()?.runsNormally() == false })
                        }
                        setShaderState(context, 0, enableShaders = false)
                        val sanity = capture("sanity")
                        setShaderState(context, 0, enableShaders = true)
                        val locked = capture("locked")
                        val ownMask = if (scene.name == "kelp") {
                            (1 shl scene.color.ordinal) or (1 shl DyeColor.BLUE.ordinal)
                        } else {
                            1 shl scene.color.ordinal
                        }
                        applyMask(context, ownMask)
                        val own = capture("${scene.color.getName()}")
                        val wrongColor = scene.wrongColor ?: if (scene.color == DyeColor.BROWN) DyeColor.ORANGE else DyeColor.BROWN
                        applyMask(context, 1 shl wrongColor.ordinal)
                        val wrong = capture("wrong-${wrongColor.getName()}")
                        scene.ids.forEachIndexed { index, id ->
                            evaluate(id, index, scene, sanity, locked, own, wrong)?.let { failures += it }
                        }
                    } finally {
                        if (freezeAnimations) {
                            singleplayer.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(false) })
                            singleplayer.connection.waitForClientboundPackets()
                            context.waitFor(Predicate { it.level?.tickRateManager()?.runsNormally() == true })
                        }
                    }
                }
            }
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { "Issue #1 region failures (${failures.size}):\n${failures.joinToString("\n")}" }
    }

    private fun buildScene(level: ServerLevel, scene: Scene) {
        val white = Blocks.CONCRETE.white().defaultBlockState()
        for (x in -5..5) {
            for (y in 64..70) {
                for (z in -5..4) {
                    val boundary = y == 64 || z == 3 || x == -5 || x == 5
                    level.setBlockAndUpdate(BlockPos(x, y, z), if (boundary) white else Blocks.AIR.defaultBlockState())
                }
            }
        }
        if (scene.plant) {
            for (x in -1..1) {
                level.setBlockAndUpdate(BlockPos(x, 68, 2), white)
                if (scene.name == "kelp") {
                    for (y in 65..67) {
                        level.setBlockAndUpdate(BlockPos(x, y, 1), Blocks.GLASS.defaultBlockState())
                        level.setBlockAndUpdate(BlockPos(x, y, 2), Blocks.WATER.defaultBlockState())
                    }
                    for (y in 65..67) {
                        for (side in listOf(-2, 2)) {
                            level.setBlockAndUpdate(BlockPos(side, y, 2), white)
                        }
                    }
                }
                if (scene.downward) {
                    level.setBlockAndUpdate(BlockPos(x, 67, 2), scene.stateOf(scene.ids[1]))
                    level.setBlockAndUpdate(BlockPos(x, 66, 2), scene.stateOf(scene.ids[1]))
                    level.setBlockAndUpdate(BlockPos(x, 65, 2), scene.stateOf(scene.ids[0]))
                } else {
                    level.setBlockAndUpdate(BlockPos(x, 64, 2), Blocks.CLAY.defaultBlockState())
                    level.setBlockAndUpdate(BlockPos(x, 65, 2), state(scene.ids[1]))
                    level.setBlockAndUpdate(BlockPos(x, 66, 2), state(scene.ids[1]))
                    level.setBlockAndUpdate(BlockPos(x, 67, 2), state(scene.ids[0]))
                }
            }
        } else {
            scene.ids.forEachIndexed { index, id ->
                val pos = BlockPos(if (index % 2 == 0) -1 else 1, if (index < 2) 65 else 67, 2)
                var block = state(id)
                if (block.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                    block = block.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                }
                if (block.hasProperty(BlockStateProperties.ROTATION_16)) {
                    block = block.setValue(BlockStateProperties.ROTATION_16, 0)
                }
                if (id.contains("hanging_sign")) {
                    level.setBlockAndUpdate(pos.above(), white)
                    if (id.contains("wall_hanging")) level.setBlockAndUpdate(pos.west(), white)
                }
                level.setBlockAndUpdate(pos, block)
            }
        }
        scene.ids.forEach { id ->
            check((65..67).any { y -> (-1..1).any { x -> level.getBlockState(BlockPos(x, y, 2)).block == state(id).block } }) {
                "Fixture lost $id before synchronization"
            }
        }
    }

    private fun evaluate(
        id: String,
        index: Int,
        scene: Scene,
        sanity: BufferedImage,
        locked: BufferedImage,
        own: BufferedImage,
        wrong: BufferedImage,
    ): String? {
        check(listOf(locked, own, wrong).all { it.width == sanity.width && it.height == sanity.height })
        val upper = if (scene.plant) {
            (index == 0) == !scene.downward
        } else {
            index >= 2
        }
        val left = if (scene.plant || index % 2 == 1) sanity.width / 5 else sanity.width / 2
        val right = if (scene.plant || index % 2 == 0) sanity.width * 4 / 5 else sanity.width / 2
        val top = if (upper) {
            sanity.height / 8
        } else if (scene.plant && index == 0) {
            sanity.height * 2 / 3
        } else {
            sanity.height / 2
        }
        val bottom = if (upper) {
            if (scene.plant && index == 0) sanity.height / 3 else sanity.height / 2
        } else {
            sanity.height * 7 / 8
        }
        val evidence = mutableListOf<PixelEvidence>()
        val lockedEvidence = mutableListOf<PixelEvidence>()
        val leakEvidence = mutableListOf<PixelEvidence>()
        var gray = 0
        var restored = 0
        for (y in top until bottom step SAMPLE_STEP) {
            for (x in left until right step SAMPLE_STEP) {
                val original = Rgb.fromArgb(sanity.getRGB(x, y))
                // A gray pixel cannot satisfy both spread > 28 and the <= 8 restoration bound.
                if (scene.name == "pale_oak") {
                    if (original.red <= original.blue + 3 || original.red !in 100..190) continue
                } else if (original.channelSpread <= GRAYSCALE_TOLERANCE + 16) {
                    continue
                }
                // Kelp is drawn inside water; skip bright glass frames and deep-blue water.
                if (scene.name == "kelp" &&
                    (original.red >= 80 || original.green <= original.red + 10 || original.blue > original.green + 25)
                ) {
                    continue
                }
                val before = Rgb.fromArgb(locked.getRGB(x, y))
                val after = Rgb.fromArgb(own.getRGB(x, y))
                val other = Rgb.fromArgb(wrong.getRGB(x, y))
                evidence += PixelEvidence(x, y, original, after)
                lockedEvidence += PixelEvidence(x, y, original, before)
                if (before.channelSpread <= GRAYSCALE_TOLERANCE) gray++
                if (after.maxChannelDifference(original) <= 8) restored++
                if (other.channelSpread > GRAYSCALE_TOLERANCE) leakEvidence += PixelEvidence(x, y, original, other)
            }
        }
        val restoration = evidence.size >= MIN_PIXELS && restored >= evidence.size * 0.95
        val pass = restoration && gray == evidence.size && leakEvidence.isEmpty()
        val summary = "$id ${if (pass) "PASS" else "FAIL"}: PixelEvidence count=${evidence.size}, " +
            "gray=$gray, restored=$restored, wrongLeaks=${leakEvidence.size}, own=${scene.color}"
        println("ColorProgress issue1 $summary; RGB=${evidence.take(3)}; locked=${lockedEvidence.take(3)}; leaks=${leakEvidence.take(3)}")
        if (id == "oak_sign" || id == "oak_wall_sign") {
            println(
                "ColorProgress issue1 BROWN-control $id: ${if (restoration) "RESTORED (BER color IDs work)" else "NOT RESTORED (sign shader path needs investigation)"}",
            )
        }
        return if (pass) null else summary
    }

    private fun state(id: String): BlockState = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id)).defaultBlockState()

    private fun scenes(): List<Scene> = buildList {
        for ((wood, color) in listOf(
            "oak" to DyeColor.BROWN, "pale_oak" to DyeColor.WHITE, "acacia" to DyeColor.ORANGE,
            "crimson" to DyeColor.MAGENTA, "birch" to DyeColor.YELLOW, "bamboo" to DyeColor.YELLOW,
            "cherry" to DyeColor.PINK, "warped" to DyeColor.CYAN, "mangrove" to DyeColor.RED,
        )) {
            add(Scene(wood, color, listOf("${wood}_sign", "${wood}_wall_sign", "${wood}_hanging_sign", "${wood}_wall_hanging_sign")))
        }
        for ((prefix, color) in listOf(
            "" to DyeColor.BROWN,
            "soul_" to DyeColor.LIGHT_BLUE,
            "copper_" to DyeColor.LIME,
            "redstone_" to DyeColor.RED,
        )) {
            add(Scene("${prefix}torch", color, listOf("${prefix}torch", "${prefix}wall_torch")))
        }
        for ((plant, color) in listOf(
            "kelp" to DyeColor.LIME,
            "weeping_vines" to DyeColor.RED,
            "cave_vines" to DyeColor.ORANGE,
            "twisting_vines" to DyeColor.CYAN,
            "big_dripleaf" to DyeColor.LIME,
        )) {
            add(Scene(plant, color, listOf(plant, "${plant}_${if (plant == "big_dripleaf") "stem" else "plant"}"), plant = true))
        }
        // Glow-berry vines are orange with or without berries (no berries split): fruiting vines too must stay gray
        // when only the former bare-vine color LIME is unlocked.
        add(
            Scene(
                "cave_vines_berries",
                DyeColor.ORANGE,
                listOf("cave_vines", "cave_vines_plant"),
                plant = true,
                berries = true,
                wrongColor = DyeColor.LIME,
            ),
        )
    }

    private data class Scene(
        val name: String,
        val color: DyeColor,
        val ids: List<String>,
        val plant: Boolean = false,
        val berries: Boolean = false,
        val wrongColor: DyeColor? = null,
    ) {
        val downward: Boolean get() = ids[0] == "weeping_vines" || ids[0] == "cave_vines"

        fun stateOf(id: String): BlockState {
            val state = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id)).defaultBlockState()
            return if (state.hasProperty(BlockStateProperties.BERRIES)) state.setValue(BlockStateProperties.BERRIES, berries) else state
        }
    }

    companion object {
        private const val SAMPLE_STEP = 8
        private const val GRAYSCALE_TOLERANCE = 12
        private const val MIN_PIXELS = 12
    }
}
