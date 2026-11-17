package net.yukulab.colorprogress.iris

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

class HsvShaderParityTest {
    private fun canonical(source: String) = source.replace(Regex("//[^\\n]*"), "").replace(Regex("\\s+"), " ").trim()

    @Test
    fun `world and GUI use the same HSV constants and ownership functions`() {
        val world = canonical(
            Files.readString(Path.of("docs/dev/b1/shaderpack/ColorProgress-B1/shaders/lib/colorprogress_hsv_classify.glsl")),
        )
        val gui = canonical(Files.readString(Path.of("src/client/resources/assets/colorprogress/shaders/post/gui_grayscale.fsh")))
        assertEquals(
            world.substringAfter("const int DYE_COLOR_COUNT").substringBefore("bool isUnlocked"),
            gui.substringAfter("const int DYE_COLOR_COUNT").substringBefore("bool isUnlocked"),
        )
        assertEquals(
            world.substringAfter("float anchorWeight").substringBefore("vec4 colorprogressApplyHsv").trim(),
            gui.substringAfter("float anchorWeight").substringBefore("void main()").trim(),
        )
    }
}
