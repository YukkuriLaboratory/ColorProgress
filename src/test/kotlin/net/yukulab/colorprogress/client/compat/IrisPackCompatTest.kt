package net.yukulab.colorprogress.client.compat

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IrisPackCompatTest {
    @AfterEach
    fun removeProbe() {
        IrisPackCompat.useProbe(null)
    }

    @Test
    fun `the answer follows the pack and is not cached between calls`() {
        var active = true
        var reads = 0
        IrisPackCompat.useProbe {
            reads++
            active
        }
        assertTrue(IrisPackCompat.isColorProgressPackActive())
        active = false
        assertFalse(IrisPackCompat.isColorProgressPackActive())
        active = true
        assertTrue(IrisPackCompat.isColorProgressPackActive())
        assertEquals(3, reads)
    }

    @Test
    fun `a probe that fails reports an inactive pack from then on`() {
        var reads = 0
        IrisPackCompat.useProbe {
            reads++
            error("Iris changed")
        }
        assertFalse(IrisPackCompat.isColorProgressPackActive())
        assertFalse(IrisPackCompat.isColorProgressPackActive())
        assertEquals(1, reads)
    }
}
