package net.yukulab.colorprogress.support

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
import net.fabricmc.loader.api.FabricLoader
import net.yukulab.colorprogress.ClientUnlockState
import org.apache.commons.lang3.function.FailableConsumer
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs

internal object ClientShaderTestSupport {
    fun applyMask(context: ClientGameTestContext, mask: Int) {
        context.runOnClient(
            FailableConsumer {
                ClientUnlockState.update(mask, List(16) { 0 }, List(16) { 16 })
                ClientUnlockState.notify(mask)
            },
        )
        context.waitTicks(SHADER_RELOAD_TICKS)
    }

    fun setIrisShadersEnabled(context: ClientGameTestContext, enabled: Boolean) {
        context.runOnClient(
            FailableConsumer {
                Files.createDirectories(FabricLoader.getInstance().gameDir.resolve("config"))
                val apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi")
                val api = apiClass.getMethod("getInstance").invoke(null)
                val config = apiClass.getMethod("getConfig").invoke(api)
                val configClass = Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig")
                configClass.getMethod("setShadersEnabledAndApply", java.lang.Boolean.TYPE).invoke(config, enabled)
            },
        )
        context.waitTicks(SHADER_RELOAD_TICKS)
    }

    fun takeScreenshot(context: ClientGameTestContext, name: String): Path {
        val screenshot = context.takeScreenshot(
            TestScreenshotOptions.of(name)
                .withDestinationDir(FabricLoader.getInstance().gameDir.resolve("../../../build").normalize())
                .disableCounterPrefix(),
        )
        val file = screenshot.toFile()
        check(file.isFile) { "Screenshot file does not exist: $screenshot" }
        check(file.length() > MIN_SCREENSHOT_BYTES) {
            "Screenshot is too small (${file.length()} bytes), likely blank: $screenshot"
        }
        return screenshot
    }

    fun readScreenshot(path: Path): BufferedImage = ImageIO.read(path.toFile())
        ?: throw AssertionError("Unable to decode screenshot: $path")

    data class PixelEvidence(val x: Int, val y: Int, val before: Rgb, val after: Rgb)

    data class PixelSample(val x: Int, val y: Int, val color: Rgb)

    data class Rgb(val red: Int, val green: Int, val blue: Int) {
        val channelSpread: Int = maxOf(abs(red - green), abs(red - blue), abs(green - blue))

        fun maxChannelDifference(other: Rgb): Int = maxOf(
            abs(red - other.red),
            abs(green - other.green),
            abs(blue - other.blue),
        )

        companion object {
            fun fromArgb(argb: Int): Rgb = Rgb(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)
        }
    }

    const val SHADER_RELOAD_TICKS = 80
    const val MIN_SCREENSHOT_BYTES = 10_000L
    const val GRAYSCALE_TOLERANCE = 12
    const val RED_DOMINANCE = 25
    const val RED_GAIN = 20
    const val WORLD_COLOR_DOMINANCE = 10
    const val SAMPLE_STEP = 8
    const val ENTITY_SAMPLE_STEP = 2
    const val LILY_PAD_SAMPLE_STEP = 2
    const val ALTAR_SAMPLE_STEP = 1
    const val ALTAR_MIN_CHANNEL_SPREAD = 50
    const val ALTAR_MAX_COLOR_DIFFERENCE = 16
    const val ALTAR_REGION_LEFT = 472
    const val ALTAR_REGION_RIGHT = 640
    const val ALTAR_REGION_TOP = 177
    const val ALTAR_REGION_BOTTOM = 311

    // The through-leaves case starts sampling right of the altar's overhanging torii beams
    // (screen x 472-478). Those non-cube faces lose their block ID when Sodium rebuilds the
    // translucent-adjacent chunk section, so sampling them is geometry-culling noise, not an
    // exemption failure. The direct exemption assertion still uses the full ALTAR_REGION.
    const val ALTAR_LEAF_REGION_LEFT = 480
    const val NEIGHBOR_REGION_LEFT = 176
    const val NEIGHBOR_REGION_RIGHT = 401
    const val NEIGHBOR_REGION_TOP = 168
    const val NEIGHBOR_REGION_BOTTOM = 328
    const val LILY_PAD_GREEN_DOMINANCE = 10
    const val LILY_PAD_GREEN_GAIN = 8
    const val WATER_BLUE_DOMINANCE = 20
    const val REQUIRED_WORLD_PIXELS = 24
    const val REQUIRED_EVIDENCE_PIXELS = 12
    const val REQUIRED_ENTITY_EVIDENCE_PIXELS = 24
    const val REQUIRED_ALTAR_SATURATED_PIXELS = 8
    const val REQUIRED_ALTAR_NEIGHBOR_PIXELS = 24
    const val REQUIRED_LILY_PAD_SAMPLES = 24
    const val REQUIRED_LILY_PAD_TRANSITIONS = 12
}
