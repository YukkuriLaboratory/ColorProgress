package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.CloudStatus
import net.minecraft.core.BlockPos
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.entity.ColorBrushEffectEntity
import net.yukulab.colorprogress.registry.ModItems
import net.yukulab.colorprogress.state.ColorProgressState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.util.function.Predicate

/** Real brush use must produce tracked, growing rays, including rays whose origin is outside the view. */
class ColorBrushEffectClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        context.worldBuilder().create().use { world ->
            world.server.runOnServer(
                FailableConsumer { server ->
                    val arena = server.overworld()
                    BossFightState.get(server).apply {
                        bossContentUnlocked = false
                        fightActive = false
                    }
                    for (x in -60..90) {
                        for (y in 85..175) arena.setBlockAndUpdate(BlockPos(x, y, 40), Blocks.CONCRETE.black().defaultBlockState())
                    }
                    for (x in -24..-16) {
                        for (y in 134..143) arena.setBlockAndUpdate(BlockPos(x, y, 39), Blocks.CONCRETE.red().defaultBlockState())
                    }
                    world.connection.serverPlayer.apply {
                        setGameMode(GameType.CREATIVE)
                        isNoGravity = true
                        teleportTo(arena, 0.5, 125.0, -45.0, emptySet(), 0f, 0f, false)
                    }
                },
            )
            context.waitTick()
            world.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.renderDistance().set(6)
                    client.options.broadcastOptions()
                    client.options.bobView().set(false)
                    client.options.chunkSectionFadeInTime().set(0.0)
                    client.options.cloudStatus().set(CloudStatus.OFF)
                    client.options.fov().set(70)
                    if (!client.gui.hud.isHidden) client.gui.hud.toggle()
                },
            )
            context.input.lookAt(BlockPos(0, 126, 0))
            world.connection.waitForChunksRender()
            context.waitTicks(20)
            world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(true) })
            context.waitFor(Predicate { it.level?.tickRateManager()?.runsNormally() == false })
            try {
                for ((label, mask, shaders) in modes) {
                    setShaderState(context, mask, shaders)
                    world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(false) })
                    context.waitTicks(20)
                    world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(true) })
                    context.waitFor(Predicate { it.level?.tickRateManager()?.runsNormally() == false })
                    world.connection.waitForChunksRender(false)
                    waitForSceneCompiledAndVisible(context, BlockPos(0, 126, 40))
                    fun capture(stage: String): BufferedImage = readScreenshot(takeScreenshot(context, "color-brush-$label-$stage"))
                    lateinit var effect: ColorBrushEffectEntity
                    world.server.runOnServer(
                        FailableConsumer { server ->
                            val player = world.connection.serverPlayer
                            val arena = player.level()
                            val progress = ColorProgressState.get(server)
                            val forcedBefore = progress.grayscaleForced
                            val maskBefore = progress.unlockedMask()
                            player.teleportTo(arena, 0.5, 125.0, 0.5, emptySet(), 0f, 0f, false)
                            val stack = ItemStack(ModItems.COLOR_BRUSH, 2)
                            player.setItemInHand(InteractionHand.MAIN_HAND, stack)
                            check(ModItems.COLOR_BRUSH.use(arena, player, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS)
                            check(stack.count == 1)
                            effect = arena.allEntities.filterIsInstance<ColorBrushEffectEntity>().single { !it.isRemoved }
                            check(progress.grayscaleForced == forcedBefore && progress.unlockedMask() == maskBefore)
                            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)
                            player.teleportTo(arena, 0.5, 125.0, -45.0, emptySet(), 0f, 0f, false)
                        },
                    )
                    context.waitTick()
                    world.connection.waitForClientboundPackets()
                    context.waitFor(Predicate { it.level?.getEntity(effect.id) is ColorBrushEffectEntity })
                    context.input.lookAt(BlockPos(0, 126, 0))
                    world.connection.waitForChunksRender(false)
                    context.waitTicks(3)
                    val before = capture("before")
                    context.input.lookAt(BlockPos(64, 126, 0))
                    world.connection.waitForChunksRender(false)
                    val edgeBefore = capture("edge-before")
                    context.input.lookAt(BlockPos(0, 126, 0))
                    fun advanceTo(age: Int) {
                        world.server.runOnServer(
                            FailableConsumer { server ->
                                check(server.tickRateManager().stepGameIfPaused(age - effect.getEffectAge()))
                            },
                        )
                        context.waitFor(
                            Predicate { client ->
                                val tracked = client.level?.getEntity(effect.id) as? ColorBrushEffectEntity
                                val ageReached = if (age == ColorBrushEffectEntity.MAX_AGE) {
                                    tracked == null
                                } else {
                                    tracked?.getEffectAge() == age
                                }
                                ageReached && client.level?.tickRateManager()?.runsNormally() == false
                            },
                        )
                        world.connection.waitForClientboundPackets()
                        context.waitTick()
                    }
                    advanceTo(20)
                    val early = capture("early")
                    advanceTo(140)
                    val mature = capture("mature")
                    context.input.lookAt(BlockPos(64, 126, 0))
                    world.connection.waitForChunksRender(false)
                    val edge = capture("edge")
                    context.input.lookAt(BlockPos(0, 126, 0))
                    advanceTo(198)
                    val fading = capture("fading")
                    advanceTo(ColorBrushEffectEntity.MAX_AGE)
                    val removed = capture("removed")
                    try {
                        assertRays(label, before, early, mature, fading, removed, edgeBefore, edge)
                        check(ClientUnlockState.unlockedMask == mask) { "Using the brush changed the client's world color mask" }
                    } catch (failure: IllegalStateException) {
                        failures += "$label: ${failure.message}"
                    }
                }
            } finally {
                world.server.runOnServer(FailableConsumer { it.tickRateManager().setFrozen(false) })
                context.runOnClient(FailableConsumer { if (it.gui.hud.isHidden) it.gui.hud.toggle() })
            }
        }
        check(failures.isEmpty()) { "Color brush visual failures:\n${failures.joinToString("\n")}" }
    }

    private fun assertRays(
        label: String,
        before: BufferedImage,
        early: BufferedImage,
        mature: BufferedImage,
        fading: BufferedImage,
        removed: BufferedImage,
        edgeBefore: BufferedImage,
        edge: BufferedImage,
    ) {
        val stages = listOf("early" to early, "mature" to mature, "fading" to fading, "removed" to removed)
            .associate { (name, image) -> name to evidence(before, image) }
        val edgeEvidence = evidence(edgeBefore, edge)
        println("Color brush $label: $stages, edge=$edgeEvidence")
        check(stages.getValue("early").pixels >= 100) { "Brush use did not produce visible rays" }
        check(stages.getValue("mature").pixels > stages.getValue("early").pixels * 1.5) { "The ray burst did not grow" }
        check(stages.getValue("fading").pixels > 0) { "The gradual fade was discarded before the effect expired" }
        check(stages.getValue("fading").energy < stages.getValue("mature").energy / 4) { "The final rays did not fade" }
        check(stages.getValue("removed").pixels <= 10) { "Rays remained after the tracked effect expired" }
        check(stages.getValue("mature").white >= 100) { "The ray centers are not white" }
        val magenta = stages.getValue("mature").magenta
        if (label == "locked") check(magenta == 0) { "Locked rays gained magenta color" }
        if (label != "locked") check(magenta >= 1000) { "The ray tips lost their magenta gradient" }
        check(edgeEvidence.pixels >= 100) { "Visible ray tips were culled with their offscreen origin" }
        var worldProbe = 0
        var changedProbe = 0
        for (y in 0 until before.height) {
            for (x in 0 until before.width) {
                val color = Rgb.fromArgb(before.getRGB(x, y))
                if (color.red > 45 && color.red > color.green * 1.5 && color.red > color.blue * 1.5) {
                    worldProbe++
                    if (Rgb.fromArgb(removed.getRGB(x, y)) != color) changedProbe++
                }
            }
        }
        println("Color brush $label world probe: redPixels=$worldProbe, changedAfterUse=$changedProbe")
        if (label == "locked") check(worldProbe == 0) { "Locked world unexpectedly gained color" }
        if (label == "unlocked") check(worldProbe >= 100 && changedProbe < worldProbe / 20) { "The world color probe changed" }
    }

    private fun evidence(before: BufferedImage, after: BufferedImage): Evidence {
        var pixels = 0
        var energy = 0L
        var white = 0
        var magenta = 0
        val examples = mutableListOf<String>()
        for (y in 0 until before.height) {
            for (x in 0 until before.width) {
                val a = Rgb.fromArgb(before.getRGB(x, y))
                val b = Rgb.fromArgb(after.getRGB(x, y))
                val gain = b.red + b.green + b.blue - a.red - a.green - a.blue
                if (gain > 30) {
                    pixels++
                    energy += gain
                    if (minOf(b.red, b.green, b.blue) > 180 && b.channelSpread < 10) white++
                    if (b.red > b.green + 30 && b.blue > b.green + 30) magenta++
                    if (examples.size < 3) examples += "($x,$y):$a->$b"
                }
            }
        }
        return Evidence(pixels, energy, white, magenta, examples)
    }

    private data class Evidence(val pixels: Int, val energy: Long, val white: Int, val magenta: Int, val rgb: List<String>)

    private data class Mode(val label: String, val mask: Int, val shaders: Boolean)

    private val modes = listOf(Mode("vanilla", 0, false), Mode("locked", 0, true), Mode("unlocked", 65535, true))
}
