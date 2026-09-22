package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import com.mojang.blaze3d.platform.NativeImage
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.player.RemotePlayer
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.core.BlockPos
import net.minecraft.core.ClientAsset.ResourceTexture
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.PlayerModelType
import net.minecraft.world.entity.player.PlayerSkin
import net.minecraft.world.item.DyeColor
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
import java.awt.image.BufferedImage
import java.util.UUID

class SkinToneOrangeClientGameTest : FabricClientGameTest {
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
                    val image = NativeImage(64, 64, true)
                    for (y in 0 until 32) {
                        for (x in 0 until 64) image.setPixel(x, y, 0xFF808080.toInt())
                    }
                    // Clear the hat layer; only the actual face carries the measured bands.
                    for (y in 0 until 16) {
                        for (x in 32 until 64) image.setPixel(x, y, 0)
                    }
                    for (y in 8 until 16) {
                        val band = BANDS[
                            if (y < 11) {
                                0
                            } else if (y < 13) {
                                1
                            } else {
                                2
                            },
                        ]
                        for (x in 8 until 16) image.setPixel(x, y, band.argb)
                    }
                    client.textureManager.register(TEXTURE, DynamicTexture({ "Measured peach skin fixture" }, image))
                    val level = checkNotNull(client.level)
                    val model = object : RemotePlayer(level, GameProfile(UUID(0, 123457), "PeachFixture")) {
                        override fun getSkin(): PlayerSkin = PlayerSkin(
                            ResourceTexture(TEXTURE, TEXTURE),
                            null,
                            null,
                            PlayerModelType.WIDE,
                            true,
                        )

                        override fun tick() = Unit
                    }
                    model.id = -123457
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
                takeScreenshot(context, "skin-tone-off")
                setShaderState(context, 65535)
                val baseline = readScreenshot(takeScreenshot(context, "skin-tone-baseline"))
                val images = linkedMapOf<String, BufferedImage>()
                for ((name, mask) in listOf(
                    "locked" to 0,
                    "orange" to (1 shl DyeColor.ORANGE.ordinal),
                    "brown" to (1 shl DyeColor.BROWN.ordinal),
                )) {
                    applyMask(context, mask)
                    images[name] = readScreenshot(takeScreenshot(context, "skin-tone-$name"))
                }
                val failures = mutableListOf<String>()
                for (band in BANDS) {
                    val samples = selectSamples(baseline, band)
                    check(samples.size >= 12) { "Skin tone fixture missing ${band.name}: ${samples.size} pixels" }
                    for ((name, image) in images) {
                        val passed = samples.count { sample ->
                            val after = Rgb.fromArgb(image.getRGB(sample.x, sample.y))
                            if (name == "orange") {
                                after.channelSpread > 30 && sample.color.maxChannelDifference(after) <= 12
                            } else {
                                after.channelSpread <= 8
                            }
                        }
                        val example = samples[samples.size / 2]
                        val after = Rgb.fromArgb(image.getRGB(example.x, example.y))
                        val evidence = "band=${band.name} mask=$name passed=$passed/${samples.size} " +
                            "xy=(${example.x},${example.y}) source=${Rgb.fromArgb(band.argb)} baseline=${example.color} after=$after"
                        println("ColorProgress skin tone evidence: $evidence")
                        if (passed < samples.size * 0.95) failures += evidence
                    }
                }
                check(failures.isEmpty()) { "Skin tone ORANGE ownership failures:\n${failures.joinToString("\n")}" }
            } finally {
                applyMask(context, 0)
                context.runOnClient(
                    FailableConsumer {
                        it.options.fov().set(70)
                        it.textureManager.release(TEXTURE)
                    },
                )
            }
        }
        context.waitForScreen(TitleScreen::class.java)
    }

    private fun selectSamples(image: BufferedImage, band: Band): List<PixelSample> {
        val samples = mutableListOf<PixelSample>()
        for (y in image.height / 8 until image.height / 2) {
            for (x in image.width / 4 until image.width * 3 / 4) {
                val rgb = Rgb.fromArgb(image.getRGB(x, y))
                if (rgb.maxChannelDifference(Rgb.fromArgb(band.argb)) <= 2 &&
                    (-8..8).all { dx -> (-8..8).all { dy -> image.getRGB(x + dx, y + dy) == image.getRGB(x, y) } }
                ) {
                    samples += PixelSample(x, y, rgb)
                }
            }
        }
        return samples
    }

    private data class Band(val name: String, val argb: Int)

    companion object {
        private val TEXTURE = Identifier.fromNamespaceAndPath("colorprogress-test", "textures/entity/skin_tone_orange.png")

        // Actual PNG samples, not approximations: face UV coordinates are zero-based.
        private val BANDS = listOf(
            Band("reimu-10-12", 0xFFFBBE9C.toInt()),
            Band("reimu-10-13", 0xFFFFD1A8.toInt()),
            Band("marisa-10-12", 0xFFFFE1C1.toInt()),
        )
    }
}
