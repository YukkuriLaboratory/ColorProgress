package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.color.ColorOverrides
import net.yukulab.colorprogress.network.ColorAssignmentSync
import net.yukulab.colorprogress.registry.ModItems
import net.yukulab.colorprogress.support.ClientShaderTestSupport.GRAYSCALE_TOLERANCE
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.SHADER_STATE_TIMEOUT_TICKS
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import org.apache.commons.lang3.function.FailableFunction
import java.awt.image.BufferedImage
import java.util.function.Predicate

/**
 * Held block items must follow their own item color, the same one the GUI and tooltip use.
 * Iris resolves every BlockItem through its block's id (wheat_seeds -> wheat = YELLOW), so a
 * lime wheat_seeds override used to color the held seeds when yellow was unlocked, and the
 * curated RED sweet_berries followed the GREEN sweet_berry_bush in hand. Mod items such as the
 * unclassified (GRAY) color brush must likewise not fall back to texture-hue classification.
 */
class HeldBlockItemColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val failures = mutableListOf<String>()
        val seedsId = Identifier.withDefaultNamespace("wheat_seeds")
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
                    ColorOverrides.remove(seedsId)
                    ColorAssignmentSync.broadcast(server)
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
                setShaderState(context, 0, enableShaders = false)
                val seedsSanity = capture(context, singleplayer, Items.WHEAT_SEEDS, "held-seeds-sanity")
                val berriesSanity = capture(context, singleplayer, Items.SWEET_BERRIES, "held-berries-sanity")
                val brushSanity = capture(context, singleplayer, ModItems.COLOR_BRUSH, "held-brush-sanity")

                setShaderState(context, 0, enableShaders = true)
                setOverride(context, singleplayer) { ColorOverrides.set(seedsId, DyeColor.LIME) }
                val resolved = context.computeOnClient(
                    FailableFunction {
                        "wheat_seeds=${ColorLookup.colorOf(Items.WHEAT_SEEDS)}, " +
                            "sweet_berries=${ColorLookup.colorOf(Items.SWEET_BERRIES)}, " +
                            "color_brush=${ColorLookup.colorOf(ModItems.COLOR_BRUSH)}"
                    },
                )
                println("ColorProgress held-block-item item colors: $resolved")

                equip(context, singleplayer, Items.WHEAT_SEEDS)
                applyMask(context, 0)
                val seedsLocked = shot(context, "held-seeds-locked")
                applyMask(context, 1 shl DyeColor.YELLOW.ordinal)
                val seedsYellow = shot(context, "held-seeds-yellow")
                applyMask(context, 1 shl DyeColor.LIME.ordinal)
                val seedsLime = shot(context, "held-seeds-lime")
                failures += evaluate("seeds-locked", seedsSanity, seedsLocked, expectColored = false)
                failures += evaluate("seeds-yellow(block color)", seedsSanity, seedsYellow, expectColored = false)
                failures += evaluate("seeds-lime(item override)", seedsSanity, seedsLime, expectColored = true)

                equip(context, singleplayer, Items.SWEET_BERRIES)
                applyMask(context, 1 shl DyeColor.GREEN.ordinal)
                val berriesGreen = shot(context, "held-berries-green")
                applyMask(context, 1 shl DyeColor.RED.ordinal)
                val berriesRed = shot(context, "held-berries-red")
                failures += evaluate("berries-green(block color)", berriesSanity, berriesGreen, expectColored = false)
                failures += evaluate("berries-red(item curated)", berriesSanity, berriesRed, expectColored = true)

                equip(context, singleplayer, ModItems.COLOR_BRUSH)
                applyMask(context, 1 shl DyeColor.RED.ordinal)
                val brushRed = shot(context, "held-brush-red")
                applyMask(context, 1 shl DyeColor.GRAY.ordinal)
                val brushGray = shot(context, "held-brush-gray")
                failures += evaluate("brush-red(texture hue)", brushSanity, brushRed, expectColored = false)
                failures += evaluate("brush-gray(item default)", brushSanity, brushGray, expectColored = true)
            } finally {
                setOverride(context, singleplayer) { ColorOverrides.remove(seedsId) }
                applyMask(context, 0)
            }
        }
        context.waitForScreen(TitleScreen::class.java)
        val real = failures.filter { it.isNotEmpty() }
        check(real.isEmpty()) { "Held block item color failures (${real.size}):\n${real.joinToString("\n")}" }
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

    private fun setOverride(context: ClientGameTestContext, singleplayer: TestSingleplayerContext, change: () -> Unit) {
        val before = context.computeOnClient(FailableFunction { IrisReloader.reloadCount })
        singleplayer.server.runOnServer(
            FailableConsumer { server ->
                change()
                ColorAssignmentSync.broadcast(server)
            },
        )
        context.waitTick()
        singleplayer.connection.waitForClientboundPackets()
        // item.properties changes trigger an Iris reload; an unchanged file does not.
        context.waitFor(
            Predicate<Minecraft> { IrisReloader.isIdle && (IrisReloader.reloadCount > before || !isPackInUse()) },
            SHADER_STATE_TIMEOUT_TICKS,
        )
        context.waitTicks(3)
    }

    private fun isPackInUse(): Boolean = Class.forName("net.irisshaders.iris.Iris")
        .getMethod("isPackInUseQuick").invoke(null) as Boolean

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

    private fun capture(context: ClientGameTestContext, singleplayer: TestSingleplayerContext, item: Item, name: String): BufferedImage {
        equip(context, singleplayer, item)
        return shot(context, name)
    }

    private fun shot(context: ClientGameTestContext, name: String): BufferedImage {
        context.runOnClient(FailableConsumer { it.particleEngine.clearParticles() })
        context.waitTicks(2)
        return readScreenshot(takeScreenshot(context, name))
    }

    private fun evaluate(label: String, sanity: BufferedImage, image: BufferedImage, expectColored: Boolean): String {
        check(image.width == sanity.width && image.height == sanity.height)
        var samples = 0
        var gray = 0
        var colored = 0
        val evidence = mutableListOf<String>()
        for (y in sanity.height / 3 until sanity.height - HOTBAR_EXCLUSION step SAMPLE_STEP) {
            for (x in sanity.width / 2 until sanity.width step SAMPLE_STEP) {
                val original = Rgb.fromArgb(sanity.getRGB(x, y))
                if (original.channelSpread <= ITEM_CHROMA) continue
                val actual = Rgb.fromArgb(image.getRGB(x, y))
                samples++
                if (actual.channelSpread <= GRAYSCALE_TOLERANCE) gray++ else colored++
                if (evidence.size < 3) evidence += "($x,$y) $original->$actual"
            }
        }
        val pass = samples >= MIN_SAMPLES &&
            if (expectColored) colored >= samples * PASS_RATIO else gray >= samples * PASS_RATIO
        val summary = "held-$label ${if (pass) "PASS" else "FAIL"}: expect=${if (expectColored) "colored" else "gray"}, " +
            "samples=$samples, gray=$gray, colored=$colored"
        println("ColorProgress $summary; RGB=$evidence")
        return if (pass) "" else summary
    }

    private companion object {
        private const val EQUIP_ANIMATION_SETTLE_TICKS = 12
        private const val SAMPLE_STEP = 3
        private const val HOTBAR_EXCLUSION = 40
        private const val ITEM_CHROMA = 30
        private const val MIN_SAMPLES = 30
        private const val PASS_RATIO = 0.9
    }
}
