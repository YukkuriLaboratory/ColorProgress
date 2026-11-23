package net.yukulab.colorprogress.client.compat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

class MovingBlockShaderMarkerTest {
    private val vertex = "void main() {}\n${MovingBlockShaderMarker.UNMARKED}\n"

    @Test
    fun `only the moving block program gets the attribute`() {
        val marked = MovingBlockShaderMarker.mark("moving_block", vertex)
        assertEquals("void main() {}\n${MovingBlockShaderMarker.MARKED}\n", marked)
        for (name in listOf("block_entity", "block_entity_translucent", "terrain_solid", "entities_solid", "leash", "")) {
            assertSame(vertex, MovingBlockShaderMarker.mark(name, vertex), name)
        }
    }

    @Test
    fun `a pack without the stub is left alone`() {
        val other = "void main() {}"
        assertSame(other, MovingBlockShaderMarker.mark("moving_block", other))
        assertNull(MovingBlockShaderMarker.mark("moving_block", null))
    }

    @Test
    fun `the pack carries exactly the stub the marker replaces`() {
        val source = Files.readString(Path.of("docs/dev/b1/shaderpack/ColorProgress-B1/shaders/lib/gbuffers_textured_lit.vsh"))
        assertEquals(1, source.lines().count { it == MovingBlockShaderMarker.UNMARKED })
        assertTrue(source.contains("colorprogressMovingBlockEntity().x"))
    }
}
