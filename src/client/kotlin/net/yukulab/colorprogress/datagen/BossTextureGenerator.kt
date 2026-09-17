package net.yukulab.colorprogress.datagen

import com.google.common.hash.Hashing
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput
import net.minecraft.data.CachedOutput
import net.minecraft.data.DataProvider
import net.minecraft.world.item.DyeColor
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import javax.imageio.ImageIO
import kotlin.math.roundToInt

class BossTextureGenerator(private val packOutput: FabricPackOutput) : DataProvider {
    override fun run(output: CachedOutput): CompletableFuture<*> = CompletableFuture.runAsync {
        val base = requireNotNull(javaClass.getResourceAsStream("/assets/colorprogress/$TEXTURE_DIRECTORY/gontaro_base.png")) {
            "Missing Gontaro base atlas"
        }.use { requireNotNull(ImageIO.read(it)) }
        writeVariants(base) { name, bytes ->
            output.writeIfNeeded(
                packOutput.outputFolder.resolve("assets/colorprogress/$TEXTURE_DIRECTORY/$name"),
                bytes,
                Hashing.sha256().hashBytes(bytes),
            )
        }
    }

    override fun getName(): String = "ColorProgress Gontaro phase textures"

    companion object {
        private const val TEXTURE_DIRECTORY = "textures/entity/boss"

        // (u, v, width, height, depth) from GontaroFoxModel's Blockbench cubes.
        private val cubes = listOf(
            intArrayOf(0, 0, 5, 6, 5), intArrayOf(20, 0, 3, 2, 5),
            intArrayOf(0, 0, 1, 3, 1), intArrayOf(16, 0, 1, 3, 1),
            intArrayOf(36, 0, 2, 6, 1), intArrayOf(42, 0, 2, 6, 1),
            intArrayOf(48, 18, 4, 1, 2), intArrayOf(19, 17, 2, 1, 4),
            intArrayOf(33, 17, 2, 1, 4), intArrayOf(32, 7, 2, 5, 5),
            intArrayOf(18, 7, 2, 5, 5), intArrayOf(54, 10, 2, 6, 2),
            intArrayOf(46, 10, 2, 6, 2), intArrayOf(0, 11, 5, 8, 4),
            intArrayOf(0, 23, 5, 12, 5),
        )

        fun generate(base: Path, directory: Path) {
            val image = requireNotNull(ImageIO.read(base.toFile()))
            Files.createDirectories(directory)
            writeVariants(image) { name, bytes -> Files.write(directory.resolve(name), bytes) }
        }

        private fun isFoxUv(u: Double, v: Double): Boolean = cubes.any { cube ->
            val (x, y, width, height, depth) = cube
            // The upper strip contains top/bottom; the lower strip contains four sides.
            (v >= y && v < y + depth && u >= x + depth && u < x + depth + 2 * width) ||
                (v >= y + depth && v < y + depth + height && u >= x && u < x + 2 * (width + depth))
        }

        private fun writeVariants(base: BufferedImage, write: (String, ByteArray) -> Unit) {
            for (color in DyeColor.entries) {
                val image = BufferedImage(base.width, base.height, BufferedImage.TYPE_INT_ARGB)
                for (y in 0 until base.height) {
                    for (x in 0 until base.width) {
                        val pixel = base.getRGB(x, y)
                        val fox = isFoxUv((x + 0.5) * 112 / base.width, (y + 0.5) * 40 / base.height)
                        image.setRGB(x, y, if (fox) tint(pixel, color.textureDiffuseColor) else pixel)
                    }
                }
                val bytes = ByteArrayOutputStream().use {
                    check(ImageIO.write(image, "PNG", it))
                    it.toByteArray()
                }
                write("gontaro_phase_${color.getName()}.png", bytes)
            }
        }

        private fun tint(pixel: Int, dye: Int): Int {
            val red = pixel ushr 16 and 255
            val green = pixel ushr 8 and 255
            val blue = pixel and 255
            if (pixel ushr 24 == 0 || minOf(red, green, blue) < 200 || maxOf(red, green, blue) - minOf(red, green, blue) > 30) {
                return pixel
            }
            val luminance = (0.2126 * red + 0.7152 * green + 0.0722 * blue) / 255.0
            fun channel(shift: Int): Int = (((dye ushr shift) and 255) * luminance).roundToInt()
            return (pixel and -0x1000000) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
    }
}
