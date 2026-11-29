package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

/**
 * Reproduction: with only PURPLE unlocked, a magenta (locked) stained glass pane held in the first-person hand must
 * render gray while a purple (unlocked) one keeps its hue. The held item is drawn by gbuffers_hand(_water) where the
 * id comes from currentRenderedItemId, not from a placed block. The room is white so the pane tint is the only chroma.
 */
class HeldMagentaGlassPaneClientGameTest : FabricClientGameTest {
    private data class Case(val name: String, val item: Item, val expectGrayWhenPurpleOnly: Boolean)

    private val cases = listOf(
        Case("magenta-pane", Blocks.STAINED_GLASS_PANE.pick(DyeColor.MAGENTA).asItem(), true),
        Case("purple-pane", Blocks.STAINED_GLASS_PANE.pick(DyeColor.PURPLE).asItem(), false),
    )

    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        val purpleOnly = 1 shl DyeColor.PURPLE.ordinal
        context.worldBuilder().create().use { singleplayer ->
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(70)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                    client.options.guiScale().set(1)
                    client.resizeGui()
                },
            )
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val source = server.createCommandSourceStack()
                    server.commands.performPrefixedCommand(source, "time set noon")
                    server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                    buildScene(server.overworld())
                    val player = singleplayer.connection.serverPlayer
                    player.setGameMode(GameType.CREATIVE)
                    player.abilities.flying = true
                    player.onUpdateAbilities()
                    player.addEffect(MobEffectInstance(MobEffects.NIGHT_VISION, -1, 0, false, false))
                    player.teleportTo(server.overworld(), 0.5, 66.0, 0.5, emptySet(), 0f, 0f, false)
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            singleplayer.connection.waitForChunksRender()
            context.waitTicks(20)

            try {
                // Pass 1: shaders off (vanilla tint = baseline).
                setShaderState(context, 0, enableShaders = false)
                val baselines = cases.associate { case ->
                    equip(context, singleplayer, case.item)
                    case.name to shot(context, "held-glass-${case.name}-baseline")
                }
                // Pass 2: shaders on, only PURPLE unlocked.
                setShaderState(context, purpleOnly, enableShaders = true)
                val purpleOnlyShots = cases.associate { case ->
                    equip(context, singleplayer, case.item)
                    case.name to shot(context, "held-glass-${case.name}-purple-only")
                }
                // Pass 3 (control): shaders on, everything unlocked -> the tint must be back.
                applyMask(context, 0xFFFF)
                val allUnlockedShots = cases.associate { case ->
                    equip(context, singleplayer, case.item)
                    case.name to shot(context, "held-glass-${case.name}-all-unlocked")
                }
                for (case in cases) {
                    failures += evaluate(
                        case,
                        baselines.getValue(case.name),
                        purpleOnlyShots.getValue(case.name),
                        allUnlockedShots.getValue(case.name),
                    )
                }
            } finally {
                applyMask(context, 0)
            }
        }
        context.waitForScreen(TitleScreen::class.java)
        check(failures.isEmpty()) { "Held glass pane failures (${failures.size}):\n${failures.joinToString("\n")}" }
    }

    private fun buildScene(level: ServerLevel) {
        val white = Blocks.CONCRETE.white().defaultBlockState()
        for (x in -6..6) {
            for (y in 63..72) {
                for (z in -6..6) {
                    val boundary = y == 63 || x == -6 || x == 6 || z == -6 || z == 6
                    level.setBlockAndUpdate(BlockPos(x, y, z), if (boundary) white else Blocks.AIR.defaultBlockState())
                }
            }
        }
    }

    private fun equip(context: ClientGameTestContext, singleplayer: TestSingleplayerContext, item: Item) {
        singleplayer.server.runOnServer(
            FailableConsumer {
                val player = singleplayer.connection.serverPlayer
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item))
                player.inventoryMenu.broadcastChanges()
            },
        )
        context.waitTick()
        singleplayer.connection.waitForClientboundPackets()
        context.waitTicks(EQUIP_ANIMATION_SETTLE_TICKS)
    }

    private fun shot(context: ClientGameTestContext, name: String): BufferedImage {
        context.runOnClient(FailableConsumer { it.particleEngine.clearParticles() })
        context.waitTicks(2)
        return readScreenshot(takeScreenshot(context, name))
    }

    private fun evaluate(case: Case, baseline: BufferedImage, purpleOnly: BufferedImage, allUnlocked: BufferedImage): List<String> {
        check(purpleOnly.width == baseline.width && purpleOnly.height == baseline.height)
        var samples = 0
        var grayPurpleOnly = 0
        var grayAllUnlocked = 0
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var first: String? = null
        // The hand sits in the lower-right of the frame; skip the hotbar rows.
        for (y in baseline.height / 3 until baseline.height - HOTBAR_EXCLUSION step SAMPLE_STEP) {
            for (x in baseline.width / 2 until baseline.width step SAMPLE_STEP) {
                val off = Rgb.fromArgb(baseline.getRGB(x, y))
                // Vanilla must be tinted here, otherwise the pixel proves nothing.
                if (off.channelSpread < MIN_BASELINE_SPREAD) continue
                val locked = Rgb.fromArgb(purpleOnly.getRGB(x, y))
                val unlocked = Rgb.fromArgb(allUnlocked.getRGB(x, y))
                samples++
                if (locked.channelSpread <= GRAY_SPREAD) grayPurpleOnly++
                if (unlocked.channelSpread <= GRAY_SPREAD) grayAllUnlocked++
                sumR += locked.red
                sumG += locked.green
                sumB += locked.blue
                if (first == null) first = "($x,$y) baseline=$off purpleOnly=$locked allUnlocked=$unlocked"
            }
        }
        val mean = if (samples == 0) "n/a" else Rgb((sumR / samples).toInt(), (sumG / samples).toInt(), (sumB / samples).toInt())
        val grayRate = if (samples == 0) 0.0 else grayPurpleOnly * 100.0 / samples
        val evidence = "${case.name} expectGray=${case.expectGrayWhenPurpleOnly} samples=$samples " +
            "grayPurpleOnly=$grayPurpleOnly (${"%.1f".format(grayRate)}%) grayAllUnlocked=$grayAllUnlocked " +
            "meanPurpleOnly=$mean first=$first"
        println("ColorProgress held-glass evidence: $evidence")
        val failures = mutableListOf<String>()
        if (samples < MIN_SAMPLES) {
            failures += "Too few tinted baseline samples, scene is not valid: $evidence"
            return failures
        }
        if (case.expectGrayWhenPurpleOnly && grayPurpleOnly < samples * 9 / 10) {
            failures += "Held locked ${case.name} must be gray when only purple is unlocked: $evidence"
        }
        if (!case.expectGrayWhenPurpleOnly && grayPurpleOnly > samples / 10) {
            failures += "Held unlocked ${case.name} must keep its hue when purple is unlocked: $evidence"
        }
        if (grayAllUnlocked > samples / 10) {
            failures += "Control: held ${case.name} must be tinted when everything is unlocked: $evidence"
        }
        return failures
    }

    private companion object {
        const val EQUIP_ANIMATION_SETTLE_TICKS = 12
        const val SAMPLE_STEP = 2
        const val HOTBAR_EXCLUSION = 40
        const val MIN_BASELINE_SPREAD = 20
        const val MIN_SAMPLES = 100
        const val GRAY_SPREAD = 4
    }
}
