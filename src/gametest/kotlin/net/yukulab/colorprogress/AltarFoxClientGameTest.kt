package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.altar.AltarBlock
import net.yukulab.colorprogress.altar.AltarBlockEntity
import net.yukulab.colorprogress.altar.AltarMenu
import net.yukulab.colorprogress.color.ColorLookup
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelEvidence
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForSceneCompiledAndVisible
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage

class AltarFoxClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { singleplayer ->
            var restoreState: () -> Unit = {}
            var restoreOptions: () -> Unit = {}
            try {
                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        val state = ColorProgressState.get(server)
                        val previousUnlocked = state.unlocked.toSet()
                        val previousOffered = state.offered.mapValues { it.value.toSet() }
                        val previousOfferedNames = state.offeredNames.mapValues { (_, names) -> names.toMap() }
                        val previousPos = state.altarPos
                        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
                        val saved = config.requiredTypesPerColor.copy()
                        restoreState = {
                            DyeColor.entries.forEach {
                                state.removeUnlocked(it)
                                state.removeOffered(it)
                            }
                            previousUnlocked.forEach(state::unlock)
                            previousOffered.forEach { (color, ids) ->
                                ids.forEach { state.addOffered(color, it, previousOfferedNames[color]?.get(it)) }
                            }
                            state.setAltarPos(previousPos)
                            config.requiredTypesPerColor = saved
                        }
                        DyeColor.entries.forEach {
                            state.removeUnlocked(it)
                            state.removeOffered(it)
                            config.requiredTypesPerColor.set(it, 1)
                        }
                        val level = server.overworld()
                        // Skylight avoids randomized block-light flicker; time and weather stay fixed.
                        val source = server.createCommandSourceStack()
                        server.commands.performPrefixedCommand(source, "gamerule minecraft:advance_time false")
                        server.commands.performPrefixedCommand(source, "time set noon")
                        server.commands.performPrefixedCommand(source, "weather clear")
                        for (x in -8..8) {
                            for (z in -8..8) {
                                for (y in 64..74) {
                                    val block = when {
                                        y == 64 || x == -8 || x == 8 || z == -8 || z == 8 -> Blocks.CONCRETE.white()
                                        else -> Blocks.AIR
                                    }
                                    level.setBlockAndUpdate(BlockPos(x, y, z), block.defaultBlockState())
                                }
                            }
                        }
                        level.setBlockAndUpdate(ALTAR_POS, ModBlocks.ALTAR.defaultBlockState())
                        state.setAltarPos(ALTAR_POS)
                        check(level.getBlockState(ALTAR_POS).getValue(AltarBlock.FOX))
                        val player = singleplayer.connection.serverPlayer
                        player.setGameMode(GameType.SPECTATOR)
                        player.teleportTo(level, 0.5, 67.0, -5.0, emptySet(), 0.0F, 0.0F, false)
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                context.runOnClient(
                    FailableConsumer { client ->
                        val bobView = client.options.bobView().get()
                        val fov = client.options.fov().get()
                        val renderDistance = client.options.renderDistance().get()
                        restoreOptions = {
                            client.options.bobView().set(bobView)
                            client.options.fov().set(fov)
                            client.options.renderDistance().set(renderDistance)
                        }
                        client.options.bobView().set(false)
                        client.options.fov().set(50)
                        client.options.renderDistance().set(4)
                    },
                )
                context.input.lookAt(BlockPos(0, 66, 0))
                // Keep both captures fully colored despite the unlock broadcasts.
                if (FabricLoader.getInstance().isModLoaded("iris")) {
                    setShaderState(context, 65535)
                } else {
                    applyMask(context, 65535)
                }
                singleplayer.connection.waitForChunksRender()
                waitForSceneCompiledAndVisible(context, ALTAR_POS)
                context.waitTicks(CAPTURE_SETTLE_TICKS)
                val foxed = readScreenshot(takeScreenshot(context, "altar-foxed"))

                singleplayer.server.runOnServer(
                    FailableConsumer { server ->
                        val level = server.overworld()
                        val state = ColorProgressState.get(server)
                        val altar = level.getBlockEntity(ALTAR_POS) as AltarBlockEntity
                        val player = singleplayer.connection.serverPlayer
                        val menu = AltarMenu(5, player.inventory, altar)
                        DyeColor.entries.forEachIndexed { index, color ->
                            val item = BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:${color.getName()}_wool"))
                            check(ColorLookup.colorOf(ItemStack(item)) == color)
                            altar.container.setItem(0, ItemStack(item))
                            check(menu.clickMenuButton(player, 0))
                            check(color in state.unlocked)
                            check(altar.container.getItem(0).isEmpty)
                            check(level.getBlockState(ALTAR_POS).getValue(AltarBlock.FOX) == (index < 15)) {
                                "FOX must remain until the final color (color=$color)"
                            }
                        }
                        check(state.allColorsUnlocked())
                        check(!level.getBlockState(ALTAR_POS).getValue(AltarBlock.FOX))
                    },
                )
                context.waitTick()
                singleplayer.connection.waitForClientboundPackets()
                context.runOnClient(
                    FailableConsumer { client ->
                        check(!checkNotNull(client.level).getBlockState(ALTAR_POS).getValue(AltarBlock.FOX)) {
                            "Client did not receive the foxless block update"
                        }
                    },
                )
                applyMask(context, 65535)
                singleplayer.connection.waitForChunksRender()
                waitForSceneCompiledAndVisible(context, ALTAR_POS)
                val foxless = readScreenshot(takeScreenshot(context, "altar-foxless"))
                assertFoxDisappeared(foxed, foxless)
            } finally {
                singleplayer.server.runOnServer(FailableConsumer { restoreState() })
                context.runOnClient(FailableConsumer { restoreOptions() })
                if (FabricLoader.getInstance().isModLoaded("iris")) {
                    setIrisShadersEnabled(context, true)
                }
            }
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun assertFoxDisappeared(before: BufferedImage, after: BufferedImage) {
        check(before.width == after.width && before.height == after.height)
        // Same fixed camera and altar search region as AltarModelClientGameTest.
        val left = before.width / 4
        val right = before.width * 3 / 4
        val top = before.height / 8
        val bottom = before.height * 3 / 4
        val changed = mutableListOf<PixelEvidence>()
        var outsideChanged = 0
        var outsideSample: PixelEvidence? = null
        for (y in 0 until before.height) {
            for (x in 0 until before.width) {
                if (before.getRGB(x, y) == after.getRGB(x, y)) continue
                val evidence = PixelEvidence(x, y, Rgb.fromArgb(before.getRGB(x, y)), Rgb.fromArgb(after.getRGB(x, y)))
                if (x in left until right && y in top until bottom) {
                    changed.add(evidence)
                } else {
                    outsideChanged++
                    if (outsideSample == null) outsideSample = evidence
                }
            }
        }
        val samples = if (changed.isEmpty()) emptyList() else listOf(changed.first(), changed[changed.size / 2], changed.last())
        println(
            "ColorProgress altar fox evidence: changed=${changed.size}, outsideChanged=$outsideChanged, bbox=[$left,$top,$right,$bottom]",
        )
        samples.forEach { println("ColorProgress altar fox sample RGB: $it") }
        check(outsideChanged == 0) { "Camera/background changed outside altar bbox: count=$outsideChanged, sample=$outsideSample" }
        check(changed.size > MIN_CHANGED_PIXELS) { "Fox+torii geometry did not change: changed=${changed.size}" }
    }

    companion object {
        private val ALTAR_POS = BlockPos(0, 65, 0)
        private const val MIN_CHANGED_PIXELS = 100

        // Post-camera render convergence was previously supplied implicitly by the fixed 80-tick shader waits.
        private const val CAPTURE_SETTLE_TICKS = 20
    }
}
