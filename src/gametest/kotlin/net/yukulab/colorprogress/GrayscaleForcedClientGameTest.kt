package net.yukulab.colorprogress

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.BlockPos
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.network.payload.UnlockStateS2CPayload
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelEvidence
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.waitForShaderState
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.nio.file.Files

class GrayscaleForcedClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        lateinit var saved: UnlockStateS2CPayload
        var guiScale = 0
        var fov = 70
        var bobView = true
        var shadersEnabled = true
        context.runOnClient(
            FailableConsumer { client ->
                saved = UnlockStateS2CPayload(
                    ClientUnlockState.unlockedMask,
                    ClientUnlockState.counts.toList(),
                    ClientUnlockState.required.toList(),
                    ClientUnlockState.offered,
                    ClientUnlockState.bossUnlocked,
                    ClientUnlockState.grayscaleForced,
                    ClientUnlockState.offeredNames,
                )
                guiScale = client.options.guiScale().get()
                fov = client.options.fov().get()
                bobView = client.options.bobView().get()
                val apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi")
                val api = apiClass.getMethod("getInstance").invoke(null)
                shadersEnabled = apiClass.getMethod("isShaderPackInUse").invoke(api) as Boolean
            },
        )
        val prefix = "forced-grayscale-${System.currentTimeMillis()}"
        try {
            context.worldBuilder().create().use { world ->
                world.server.runOnServer(
                    FailableConsumer { server ->
                        val level = server.overworld()
                        for (x in -5..5) {
                            for (z in -5..5) {
                                level.setBlockAndUpdate(BlockPos(x, 124, z), Blocks.STONE.defaultBlockState())
                                for (y in 125..130) {
                                    val block = if (z == 3) Blocks.WOOL.pick(DyeColor.RED) else Blocks.AIR
                                    level.setBlockAndUpdate(BlockPos(x, y, z), block.defaultBlockState())
                                }
                            }
                        }
                        val player = world.connection.serverPlayer
                        player.setGameMode(GameType.SURVIVAL)
                        player.teleportTo(level, 0.5, 125.0, -3.5, emptySet(), 0f, 0f, false)
                    },
                )
                context.waitTick()
                world.connection.waitForClientboundPackets()
                context.runOnClient(
                    FailableConsumer { client ->
                        client.options.guiScale().set(1)
                        client.resizeGui()
                        client.options.fov().set(50)
                        client.options.bobView().set(false)
                    },
                )
                context.input.lookAt(BlockPos(0, 127, 3))
                world.connection.waitForChunksRender()
                applyPayload(context, payload(false), shadersEnabled = false)
                world.connection.waitForChunksRender(false)
                val baseline = readScreenshot(takeScreenshot(context, "$prefix-world-baseline"))
                applyPayload(context, payload(true), shadersEnabled = true)
                assertStateAndInclude(context, true)
                world.connection.waitForChunksRender(false)
                val forcedWorld = readScreenshot(takeScreenshot(context, "$prefix-world-forced"))
                showInventory(context)
                val forcedGui = readScreenshot(takeScreenshot(context, "$prefix-gui-forced"))
                applyPayload(context, payload(false))
                assertStateAndInclude(context, false)
                val releasedGui = readScreenshot(takeScreenshot(context, "$prefix-gui-released"))
                context.setScreen { null }
                context.waitForScreen(null)
                world.connection.waitForChunksRender(false)
                val releasedWorld = readScreenshot(takeScreenshot(context, "$prefix-world-released"))
                assertTransition("world", baseline, forcedWorld, releasedWorld, false)
                assertTransition("GUI", releasedGui, forcedGui, releasedGui, true)
            }
        } finally {
            context.setScreen { null }
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.guiScale().set(guiScale)
                    client.options.fov().set(fov)
                    client.options.bobView().set(bobView)
                    client.resizeGui()
                },
            )
            applyPayload(context, saved, shadersEnabled = shadersEnabled)
        }
    }

    private fun payload(forced: Boolean) = UnlockStateS2CPayload(
        unlockedMask = 0xFFFF,
        counts = List(16) { 16 },
        requiredCounts = List(16) { 16 },
        offered = List(16) { emptyList() },
        bossUnlocked = false,
        grayscaleForced = forced,
    )

    private fun applyPayload(context: ClientGameTestContext, payload: UnlockStateS2CPayload, shadersEnabled: Boolean? = null) {
        val effectiveMask = if (payload.grayscaleForced) 0 else payload.unlockedMask
        waitForShaderState(context, expectedMask = effectiveMask, expectedShadersOn = shadersEnabled) {
            // The registered receiver is an inline lambda, not a callable handler. Mirror its
            // payload-to-state entry point, including the effective-mask listener notification.
            ClientUnlockState.update(
                payload.unlockedMask,
                payload.counts,
                payload.requiredCounts,
                payload.offered,
                payload.bossUnlocked,
                payload.grayscaleForced,
                payload.offeredNames,
            )
            ClientUnlockState.notify(ClientUnlockState.effectiveMask)
            if (shadersEnabled != null) {
                Files.createDirectories(FabricLoader.getInstance().gameDir.resolve("config"))
                val apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi")
                val api = apiClass.getMethod("getInstance").invoke(null)
                val config = apiClass.getMethod("getConfig").invoke(api)
                Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig")
                    .getMethod("setShadersEnabledAndApply", java.lang.Boolean.TYPE)
                    .invoke(config, shadersEnabled)
            }
        }
    }

    private fun assertStateAndInclude(context: ClientGameTestContext, forced: Boolean) {
        context.runOnClient(
            FailableConsumer {
                check(ClientUnlockState.unlockedMask == 0xFFFF) { "Forced grayscale changed the true unlock mask" }
                check(ClientUnlockState.grayscaleForced == forced)
                val expected = if (forced) 0 else 65535
                check(ClientUnlockState.effectiveMask == expected)
                val include = Files.readString(ShaderpackDeployer.packDirectory().resolve("shaders/lib/colorprogress_unlocked.glsl"))
                check(include.lineSequence().any { it == "#define UNLOCKED_MASK $expected" }) { "Wrong shader include: $include" }
                println("Forced grayscale include: forced=$forced, trueMask=${ClientUnlockState.unlockedMask}, ${include.trim()}")
            },
        )
    }

    private fun showInventory(context: ClientGameTestContext) {
        context.setScreen {
            val player = checkNotNull(Minecraft.getInstance().player)
            player.inventoryMenu.getSlot(9).set(ItemStack(Items.WOOL.pick(DyeColor.RED)))
            InventoryScreen(player)
        }
        context.waitForScreen(InventoryScreen::class.java)
        context.waitTicks(5)
    }

    private fun assertTransition(label: String, baseline: BufferedImage, forced: BufferedImage, released: BufferedImage, gui: Boolean) {
        check(baseline.width == forced.width && baseline.height == forced.height)
        check(baseline.width == released.width && baseline.height == released.height)
        val left = if (gui) (baseline.width - 176) / 2 + 8 else baseline.width / 3
        val top = if (gui) (baseline.height - 166) / 2 + 84 else baseline.height / 3
        val width = if (gui) 16 else baseline.width / 3
        val height = if (gui) 16 else baseline.height / 3
        val samples = buildList {
            for (y in top until top + height) {
                for (x in left until left + width) {
                    val original = Rgb.fromArgb(baseline.getRGB(x, y))
                    if (original.red - maxOf(original.green, original.blue) >= 30) {
                        add(PixelEvidence(x, y, Rgb.fromArgb(forced.getRGB(x, y)), Rgb.fromArgb(released.getRGB(x, y))))
                    }
                }
            }
        }
        val gray = samples.count { it.before.channelSpread <= 8 }
        val restored = samples.count { it.after.red - maxOf(it.after.green, it.after.blue) >= 25 }
        val transitions = samples.count { it.before.channelSpread <= 8 && it.after.red - maxOf(it.after.green, it.after.blue) >= 25 }
        val evidence = "$label samples=${samples.size}, gray=$gray, restored=$restored, transitions=$transitions, " +
            "maxForcedSpread=${samples.maxOfOrNull { it.before.channelSpread }}, RGB=${samples.take(8)}"
        println("Forced grayscale pixel evidence: $evidence")
        check(samples.size >= 12) { "No deterministic red target: $evidence" }
        check(gray == samples.size && restored >= samples.size * 0.95 && transitions >= samples.size * 0.95) {
            "Forced grayscale $label did not transition from grayscale to saturated red: $evidence"
        }
    }
}
