package net.yukulab.colorprogress.datagen

import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

class BossTextureGeneratorTest {
    @TempDir
    lateinit var directory: Path

    private val basePath = Path.of("src/main/resources/assets/colorprogress/textures/entity/boss/gontaro_base.png")

    @Test
    fun `orange tints known fur and preserves dark pixels`() {
        BossTextureGenerator.generate(basePath, directory)
        val orangePath = directory.resolve("gontaro_phase_orange.png")
        assertTrue(Files.exists(orangePath), "Generator must write gontaro_phase_orange.png")
        val base = ImageIO.read(basePath.toFile())
        val orange = ImageIO.read(orangePath.toFile())
        assertEquals(-1, base.getRGB(13, 11), "Known white face UV pixel")
        assertEquals(0xFFF9801D.toInt(), orange.getRGB(13, 11))
        val pixel = orange.getRGB(13, 11)
        assertTrue((pixel ushr 16 and 255) > 200)
        assertTrue((pixel ushr 8 and 255) in 100..180)
        assertTrue((pixel and 255) < 80)
        assertEquals(0xFF212121.toInt(), base.getRGB(12, 12))
        assertEquals(base.getRGB(12, 12), orange.getRGB(12, 12))
        for (y in 0 until base.height) {
            for (x in 0 until base.width) {
                val original = base.getRGB(x, y)
                val channels = listOf(original ushr 16 and 255, original ushr 8 and 255, original and 255)
                assertEquals(original ushr 24, orange.getRGB(x, y) ushr 24, "alpha at $x,$y")
                if (channels.min() < 200 || channels.max() - channels.min() > 30 || x >= 124) {
                    assertEquals(original, orange.getRGB(x, y), "untinted pixel at $x,$y")
                }
            }
        }
    }

    @Test
    fun `shading threshold alpha and UV exclusions are preserved`() {
        val base = BufferedImage(224, 80, BufferedImage.TYPE_INT_ARGB)
        base.setRGB(13, 11, 0x80E6E6E6.toInt())
        base.setRGB(14, 11, 0xFFC7C7C7.toInt())
        base.setRGB(15, 11, 0xFFC8E8C8.toInt())
        base.setRGB(200, 70, -1)
        val input = directory.resolve("input.png")
        ImageIO.write(base, "PNG", input.toFile())
        val output = directory.resolve("phases")
        BossTextureGenerator.generate(input, output)
        val orange = ImageIO.read(output.resolve("gontaro_phase_orange.png").toFile())
        assertEquals(0x80E1731A.toInt(), orange.getRGB(13, 11))
        assertEquals(base.getRGB(14, 11), orange.getRGB(14, 11))
        assertEquals(base.getRGB(15, 11), orange.getRGB(15, 11))
        assertEquals(-1, orange.getRGB(200, 70))
    }

    @Test
    fun `all sixteen phases are deterministic and use dye diffuse colors`() {
        BossTextureGenerator.generate(basePath, directory)
        val first = DyeColor.entries.associateWith { color ->
            val path = directory.resolve("gontaro_phase_${color.getName()}.png")
            assertEquals(color.textureDiffuseColor, ImageIO.read(path.toFile()).getRGB(13, 11))
            Files.readAllBytes(path)
        }
        assertEquals(16L, Files.list(directory).use { it.count() })
        BossTextureGenerator.generate(basePath, directory)
        first.forEach { (color, bytes) ->
            assertArrayEquals(bytes, Files.readAllBytes(directory.resolve("gontaro_phase_${color.getName()}.png")))
        }
    }
}
