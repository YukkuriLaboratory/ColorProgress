package net.yukulab.colorprogress.datagen

import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroEntity
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

class BossTexturesTest {
    @Test
    fun `all phases use the unmodified supplied atlases without generated duplicates`() {
        val resources = Path.of("src/main/resources/assets/colorprogress")
        val provided = Path.of("docs/media/2026-09-21-gontaro-skin/provided")
        for (phase in BossPhase.entries) {
            val texture = GontaroEntity.textureForPhase(phase.number).path
            val path = resources.resolve(texture)
            val original = if (phase == BossPhase.BLACK) {
                resources.resolve("textures/entity/boss/gontaro_base.png")
            } else {
                provided.resolve("altar_fox_${phase.dye.getName()}.png")
            }
            assertArrayEquals(Files.readAllBytes(original), Files.readAllBytes(path), phase.name)
            val image = ImageIO.read(path.toFile())
            assertEquals(224, image.width)
            assertEquals(80, image.height)
            assertFalse(Files.exists(Path.of("src/main/generated/assets/colorprogress").resolve(texture)))
        }
        assertEquals("textures/entity/boss/gontaro_base.png", GontaroEntity.textureForPhase(BossPhase.BLACK.number).path)
    }
}
