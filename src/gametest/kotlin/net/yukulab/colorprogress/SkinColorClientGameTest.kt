package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.player.RemotePlayer
import net.minecraft.core.BlockPos
import net.minecraft.core.ClientAsset.ResourceTexture
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.PlayerModelType
import net.minecraft.world.entity.player.PlayerSkin
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.support.ClientShaderTestSupport.PixelSample
import net.yukulab.colorprogress.support.ClientShaderTestSupport.Rgb
import net.yukulab.colorprogress.support.ClientShaderTestSupport.applyMask
import net.yukulab.colorprogress.support.ClientShaderTestSupport.readScreenshot
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setIrisShadersEnabled
import net.yukulab.colorprogress.support.ClientShaderTestSupport.setShaderState
import net.yukulab.colorprogress.support.ClientShaderTestSupport.takeScreenshot
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.Color
import java.awt.image.BufferedImage
import java.util.UUID
import kotlin.math.abs

class SkinColorClientGameTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        context.worldBuilder().create().use { singleplayer ->
            singleplayer.server.runOnServer(
                FailableConsumer { server ->
                    val level = server.overworld()
                    server.commands.performPrefixedCommand(server.createCommandSourceStack(), "time set noon")
                    server.commands.performPrefixedCommand(server.createCommandSourceStack(), "gamerule minecraft:advance_time false")
                    val player = singleplayer.connection.serverPlayer
                    player.setGameMode(GameType.SPECTATOR)
                    player.teleportTo(level, 0.5, 65.0, -4.0, emptySet(), 0.0F, 0.0F, false)
                    for (x in -6..6) {
                        for (z in -6..6) {
                            for (y in 64..75) {
                                level.setBlockAndUpdate(
                                    BlockPos(x, y, z),
                                    if (y == 64 || z == 4) Blocks.CONCRETE.white().defaultBlockState() else Blocks.AIR.defaultBlockState(),
                                )
                            }
                        }
                    }
                },
            )
            context.waitTick()
            singleplayer.connection.waitForClientboundPackets()
            context.runOnClient(
                FailableConsumer { client ->
                    client.options.fov().set(35)
                    client.options.bobView().set(false)
                    client.options.renderDistance().set(4)
                    val level = checkNotNull(client.level)
                    // A real player entity/model, no held item or classified block/item ID.
                    val model = object : RemotePlayer(level, GameProfile(UUID(0, 123456), "SkinFixture")) {
                        override fun getSkin(): PlayerSkin = PlayerSkin(
                            ResourceTexture(Identifier.fromNamespaceAndPath("colorprogress-test", "entity/synthetic_skin")),
                            null,
                            null,
                            PlayerModelType.WIDE,
                            true,
                        )

                        override fun tick() = Unit
                    }
                    model.id = -123456
                    model.setPos(0.0, 65.0, 0.0)
                    model.yRot = 180.0F
                    model.yHeadRot = 180.0F
                    model.yBodyRot = 180.0F
                    model.setOldPosAndRot()
                    level.addEntity(model)
                },
            )
            context.input.lookAt(BlockPos(0, 66, 0))
            singleplayer.connection.waitForChunksRender()
            try {
                setIrisShadersEnabled(context, false)
                takeScreenshot(context, "skin-off")
                setShaderState(context, 65535)
                val baseline = readScreenshot(takeScreenshot(context, "skin-baseline"))
                val images = linkedMapOf<String, BufferedImage>()
                for ((name, mask) in listOf("locked" to 0, "red" to (1 shl 14), "orange" to 2, "yellow" to 16)) {
                    applyMask(context, mask)
                    images[name] = readScreenshot(takeScreenshot(context, "skin-$name"))
                }
                val failures = mutableListOf<String>()
                for (band in BANDS) {
                    val samples = selectSamples(baseline, band)
                    check(samples.size >= 12) { "Skin fixture missing ${band.name}: ${samples.size} pixels" }
                    for ((name, image) in images) {
                        val restore = name == band.owner
                        val passed = samples.count { sample ->
                            val after = Rgb.fromArgb(image.getRGB(sample.x, sample.y))
                            if (restore) sample.color.maxChannelDifference(after) <= 12 else after.channelSpread <= 8
                        }
                        val example = samples[samples.size / 2]
                        val after = Rgb.fromArgb(image.getRGB(example.x, example.y))
                        val evidence = "band=${band.name} mask=$name restore=$restore passed=$passed/${samples.size} " +
                            "xy=(${example.x},${example.y}) baseline=${example.color} after=$after"
                        println("ColorProgress skin evidence: $evidence")
                        if (passed < samples.size * 0.95) failures += evidence
                    }
                }
                check(failures.isEmpty()) { "Skin HSV ownership failures:\n${failures.joinToString("\n")}" }
            } finally {
                applyMask(context, 0)
                context.runOnClient(FailableConsumer { it.options.fov().set(70) })
            }
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun selectSamples(image: BufferedImage, band: Band): List<PixelSample> {
        val samples = mutableListOf<PixelSample>()
        for (y in image.height / 8 until image.height * 7 / 8) {
            for (x in image.width / 4 until image.width * 3 / 4) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                val hsv = Color.RGBtoHSB(rgb.red, rgb.green, rgb.blue, null)
                if (abs(hsv[0] * 360 - band.hue) <= 2 && abs(hsv[1] - band.saturation) <= 0.045 &&
                    abs(rgb.red - band.value) <= 2 &&
                    (-8..8).all { dx -> (-8..8).all { dy -> image.getRGB(x + dx, y + dy) == image.getRGB(x, y) } }
                ) {
                    samples += PixelSample(x, y, rgb)
                }
            }
        }
        return samples
    }

    private data class Band(val name: String, val hue: Float, val saturation: Float, val value: Int, val owner: String)

    companion object {
        private val BANDS = listOf(
            Band("red-anchor", 3.9F, 0.79F, 176, "red"),
            Band("red-muted", 12.0F, 0.62F, 145, "red"),
            Band("red-dark", 14.3F, 0.875F, 72, "red"),
            Band("blonde-25", 22.8F, 0.812F, 250, "yellow"),
            Band("blonde-30", 30.9F, 0.81F, 237, "yellow"),
            Band("blonde-35", 35.0F, 0.79F, 252, "yellow"),
            Band("blonde-45", 45.5F, 0.79F, 252, "yellow"),
            Band("orange-control", 27.7F, 0.98F, 250, "orange"),
        )
    }
}
