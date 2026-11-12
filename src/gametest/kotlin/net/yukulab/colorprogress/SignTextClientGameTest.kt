package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.SignBlockEntity
import net.minecraft.world.level.block.entity.SignText
import net.minecraft.world.level.block.entity.SignTextSlot
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.yukulab.colorprogress.network.payload.UnlockStateS2CPayload
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelEvidence
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForShaderState
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage
import kotlin.math.abs

class SignTextClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val saved = context.computeOnClient(
            FailableFunction { client ->
                val irisConfig = Class.forName("net.irisshaders.iris.Iris").getMethod("getIrisConfig").invoke(null)
                SavedState(
                    client.options.fov().get(),
                    client.options.bobView().get(),
                    client.options.renderDistance().get(),
                    irisConfig.javaClass.getMethod("areShadersEnabled").invoke(irisConfig) as Boolean,
                    UnlockStateS2CPayload(
                        ClientUnlockState.unlockedMask,
                        ClientUnlockState.counts.toList(),
                        ClientUnlockState.required.toList(),
                        ClientUnlockState.offered,
                        ClientUnlockState.bossUnlocked,
                        ClientUnlockState.grayscaleForced,
                        ClientUnlockState.offeredNames,
                        ClientUnlockState.offeredTints,
                    ),
                )
            },
        )
        val captures = FontKind.entries.associateWith { mutableMapOf<String, Capture>() }
        try {
            context.worldBuilder().create().use { singleplayer ->
                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        val source = server.createCommandSourceStack()
                        server.commands.performPrefixedCommand(source, "time set noon")
                        server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                        server.commands.performPrefixedCommand(source, "weather clear")
                        buildScene(server.overworld())
                        val player = singleplayer.connection.serverPlayer
                        player.setGameMode(GameType.SPECTATOR)
                        player.teleportTo(server.overworld(), 0.5, 64.88, -3.5, emptySet(), 0f, 0f, false)
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                context.runOnClient(
                    FailableConsumer { client ->
                        client.options.fov().set(35)
                        client.options.bobView().set(false)
                        client.options.renderDistance().set(4)
                    },
                )
                context.input.lookAt(BlockPos(0, 66, 2))
                singleplayer.connection.waitForChunksRender()
                context.waitTicks(20)

                for ((label, mask) in listOf("off" to 0, "locked" to 0, "unlocked" to 0xFFFF)) {
                    setShaderState(context, mask, enableShaders = label != "off")
                    fun capture(font: FontKind?): BufferedImage {
                        singleplayer.server.runOnServer(FailableConsumer { setText(it.overworld(), font) })
                        context.waitTick()
                        singleplayer.connection.waitForClientboundPackets()
                        singleplayer.connection.waitForChunksRender(false)
                        waitForSceneCompiledAndVisible(context, BlockPos(0, 66, 2))
                        context.waitTicks(3)
                        return readScreenshot(takeScreenshot(context, "sign-text-$label-${font?.name?.lowercase() ?: "blank"}"))
                    }
                    val blank = capture(null)
                    for (font in FontKind.entries) {
                        captures.getValue(font)[label] = Capture(blank, capture(font))
                    }
                }
            }
            context.waitForScreen(TitleScreen::class.java)
        } finally {
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(saved.fov)
                    client.options.bobView().set(saved.bobView)
                    client.options.renderDistance().set(saved.renderDistance)
                },
            )
            setIrisShadersEnabled(context, saved.shadersEnabled)
            val state = saved.unlockState
            waitForShaderState(context, expectedMask = if (state.grayscaleForced) 0 else state.unlockedMask) {
                ClientUnlockState.update(
                    state.unlockedMask,
                    state.counts,
                    state.requiredCounts,
                    state.offered,
                    state.bossUnlocked,
                    state.grayscaleForced,
                    state.offeredNames,
                    state.offeredTints,
                )
                ClientUnlockState.notify(ClientUnlockState.effectiveMask)
            }
        }
        val failures = FontKind.entries.flatMap { font ->
            val fontCaptures = captures.getValue(font)
            val reference = fontCaptures.getValue("off").blank
            for ((label, capture) in fontCaptures) {
                check(listOf(capture.blank, capture.written).all { it.width == reference.width && it.height == reference.height }) {
                    "$font $label screenshot dimensions differ from ${reference.width}x${reference.height}"
                }
            }
            cases.flatMap { evaluate(it, font, fontCaptures) }
        }
        check(failures.isEmpty()) { "Sign text visibility failures:\n${failures.joinToString("\n")}" }
    }

    private fun buildScene(level: ServerLevel) {
        val white = Blocks.CONCRETE.white().defaultBlockState()
        for (x in -5..5) {
            for (y in 64..70) {
                for (z in -5..4) {
                    level.setBlockAndUpdate(
                        BlockPos(x, y, z),
                        if (y == 64 || z == 3) white else Blocks.AIR.defaultBlockState(),
                    )
                }
            }
        }
        for (case in cases) {
            val block = if (case.hanging) Blocks.OAK_HANGING_SIGN else Blocks.OAK_WALL_SIGN
            var state = block.defaultBlockState()
            if (case.hanging) {
                level.setBlockAndUpdate(case.pos.above(), white)
                state = state.setValue(BlockStateProperties.ROTATION_16, 0)
            } else {
                state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
            }
            level.setBlockAndUpdate(case.pos, state)
            check(level.getBlockEntity(case.pos) is SignBlockEntity) { "Missing ${case.name} fixture" }
        }
    }

    private fun setText(level: ServerLevel, font: FontKind?) {
        for (case in cases) {
            val sign = level.getBlockEntity(case.pos) as SignBlockEntity
            val lines = if (font == FontKind.TTF) {
                List(4) { Component.literal("MMMMMM").withStyle { it.withFont(GRAYSCALE_FONT) } }
            } else {
                listOf("MMMMMMMM", "看板の文字", "あいうえお", "文字テスト").map { Component.literal(it) }
            }
            val text = if (font != null) {
                SignText(lines, lines, if (case.glowing) DyeColor.WHITE else DyeColor.BLACK, case.glowing)
            } else {
                SignText.EMPTY
            }
            sign.setText(text, SignTextSlot.FRONT)
            sign.setText(text, SignTextSlot.BACK)
        }
    }

    private fun evaluate(case: SignCase, font: FontKind, captures: Map<String, Capture>): List<String> {
        val failures = mutableListOf<String>()
        val caseName = "${case.name} ${font.name.lowercase()}"
        val off = captures.getValue("off")
        val locked = captures.getValue("locked")
        val unlocked = captures.getValue("unlocked")
        val width = off.blank.width
        val height = off.blank.height
        val xs = if (case.pos.x < 0) width / 2 until width * 4 / 5 else width / 5 until width / 2
        val ys = if (case.hanging) height / 8 until height / 2 else height / 2 until height * 7 / 8
        val ink = mutableListOf<PixelEvidence>()
        var bodyPixels = 0
        var grayBody = 0
        var restoredBody = 0
        for (y in ys) {
            for (x in xs) {
                val blank = Rgb.fromArgb(off.blank.getRGB(x, y))
                val written = Rgb.fromArgb(off.written.getRGB(x, y))
                if (abs(luminance(written) - luminance(blank)) >= MIN_INK_CONTRAST) {
                    ink += PixelEvidence(x, y, blank, written)
                }
                if (blank.channelSpread >= 30) {
                    bodyPixels++
                    if (Rgb.fromArgb(locked.blank.getRGB(x, y)).channelSpread <= 12) grayBody++
                    if (Rgb.fromArgb(unlocked.blank.getRGB(x, y)).maxChannelDifference(blank) <= 12) restoredBody++
                }
            }
        }
        println("ColorProgress sign text $caseName baseline: ink=${ink.size}, RGB=${ink.take(3)}")
        if (ink.size < MIN_INK_PIXELS) failures += "$caseName: only ${ink.size} baseline glyph pixels"
        println("ColorProgress sign wood $caseName: samples=$bodyPixels, gray=$grayBody, restored=$restoredBody")
        if (bodyPixels < MIN_INK_PIXELS || grayBody < bodyPixels * 0.95 || restoredBody < bodyPixels * 0.95) {
            failures += "$caseName: wood control failed (samples=$bodyPixels, gray=$grayBody, restored=$restoredBody)"
        }
        if (ink.isEmpty()) return failures
        val inkXs = ink.minOf { it.x }..ink.maxOf { it.x }
        val inkYs = ink.minOf { it.y }..ink.maxOf { it.y }
        for ((label, capture) in captures.filterKeys { it != "off" }) {
            val retained = ink.filter {
                val before = luminance(Rgb.fromArgb(capture.blank.getRGB(it.x, it.y)))
                val after = luminance(Rgb.fromArgb(capture.written.getRGB(it.x, it.y)))
                val originalDelta = luminance(it.after) - luminance(it.before)
                (after - before) * originalDelta > 0 && abs(after - before) >= MIN_INK_CONTRAST / 2
            }
            var clearPixels = 0
            var filledPixels = 0
            for (y in inkYs) {
                for (x in inkXs) {
                    val blank = Rgb.fromArgb(off.blank.getRGB(x, y))
                    val written = Rgb.fromArgb(off.written.getRGB(x, y))
                    if (blank.maxChannelDifference(written) > 2) continue
                    clearPixels++
                    val onBlank = Rgb.fromArgb(capture.blank.getRGB(x, y))
                    val onWritten = Rgb.fromArgb(capture.written.getRGB(x, y))
                    if (onBlank.maxChannelDifference(onWritten) >= MIN_INK_CONTRAST / 2) filledPixels++
                }
            }
            val retainedCoordinates = retained.map { it.x to it.y }.toSet()
            val missing = ink.filterNot { (it.x to it.y) in retainedCoordinates }
            val samples = missing.ifEmpty { ink }.take(3).map {
                PixelEvidence(it.x, it.y, Rgb.fromArgb(capture.blank.getRGB(it.x, it.y)), Rgb.fromArgb(capture.written.getRGB(it.x, it.y)))
            }
            println(
                "ColorProgress sign text $caseName $label: retained=${retained.size}/${ink.size}, " +
                    "filled=$filledPixels/$clearPixels, RGB=$samples",
            )
            if (retained.size < ink.size * 0.85 || clearPixels < MIN_INK_PIXELS || filledPixels > clearPixels * 0.05) {
                failures += "$caseName $label: retained=${retained.size}/${ink.size}, filled=$filledPixels/$clearPixels"
            }
        }
        return failures
    }

    private fun luminance(rgb: Rgb): Double = rgb.red * 0.299 + rgb.green * 0.587 + rgb.blue * 0.114

    private data class Capture(val blank: BufferedImage, val written: BufferedImage)

    private enum class FontKind { RGBA, TTF }

    private data class SavedState(
        val fov: Int,
        val bobView: Boolean,
        val renderDistance: Int,
        val shadersEnabled: Boolean,
        val unlockState: UnlockStateS2CPayload,
    )

    private data class SignCase(val name: String, val pos: BlockPos, val hanging: Boolean, val glowing: Boolean)

    companion object {
        private const val MIN_INK_PIXELS = 80
        private const val MIN_INK_CONTRAST = 32
        private val GRAYSCALE_FONT = FontDescription.Resource(Identifier.fromNamespaceAndPath("colorprogress-test", "sign_grayscale"))
        private val cases = listOf(
            SignCase("wall-normal", BlockPos(-1, 65, 2), hanging = false, glowing = false),
            SignCase("wall-glowing", BlockPos(1, 65, 2), hanging = false, glowing = true),
            SignCase("hanging-normal", BlockPos(-1, 67, 2), hanging = true, glowing = false),
            SignCase("hanging-glowing", BlockPos(1, 67, 2), hanging = true, glowing = true),
        )
    }
}
