package net.yukulab.colorprogress.iris

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IrisShaderPackConfigTest {
    @Test
    fun `missing properties selects the bundled pack`() {
        val result = IrisShaderPackConfig.merge(null)

        assertTrue(result.packSelected)
        assertEquals(
            "shaderPack=ColorProgress-B1\nenableShaders=true\n",
            result.content,
        )
    }

    @Test
    fun `blank properties selects the bundled pack`() {
        val result = IrisShaderPackConfig.merge("\n")

        assertTrue(result.packSelected)
        assertEquals(
            "shaderPack=ColorProgress-B1\nenableShaders=true\n",
            result.content,
        )
    }

    @Test
    fun `existing keys are preserved while selecting the pack`() {
        val existing = "enableDebugOptions=false\ndisableUpdateMessage=true\n"

        val result = IrisShaderPackConfig.merge(existing)

        assertTrue(result.packSelected)
        assertEquals(
            "enableDebugOptions=false\ndisableUpdateMessage=true\n" +
                "shaderPack=ColorProgress-B1\nenableShaders=true\n",
            result.content,
        )
    }

    @Test
    fun `existing different shader pack selection is respected`() {
        val existing = "shaderPack=ComplementaryReimagined\nenableShaders=true\n"

        val result = IrisShaderPackConfig.merge(existing)

        assertFalse(result.packSelected)
        assertNull(result.content)
        assertEquals("ComplementaryReimagined", IrisShaderPackConfig.currentPack(existing))
    }

    @Test
    fun `legacy null shader pack value counts as unselected`() {
        val result = IrisShaderPackConfig.merge("shaderPack=null\n")

        assertTrue(result.packSelected)
        assertEquals("shaderPack=ColorProgress-B1\nenableShaders=true\n", result.content)
    }

    @Test
    fun `already selected bundled pack is left untouched`() {
        val existing = "shaderPack=ColorProgress-B1\nenableShaders=false\nmaxShadowRenderDistance=12\n"

        val result = IrisShaderPackConfig.merge(existing)

        assertTrue(result.packSelected)
        assertNull(result.content)
    }
}
