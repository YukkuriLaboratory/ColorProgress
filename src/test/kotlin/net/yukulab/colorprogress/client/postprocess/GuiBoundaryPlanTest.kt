package net.yukulab.colorprogress.client.postprocess

import net.minecraft.client.renderer.state.gui.GuiRenderState.TraverseRange.AFTER_BLUR
import net.minecraft.client.renderer.state.gui.GuiRenderState.TraverseRange.BEFORE_BLUR
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GuiBoundaryPlanTest {
    @Test
    fun rangeStartEndAndFirstDimmerOnly() {
        val plan = GuiBoundaryPlan()
        plan.addDimmer(AFTER_BLUR, 5)
        plan.addDimmer(AFTER_BLUR, 7)
        assertTrue(plan.cuts(BEFORE_BLUR, 0, 5).isEmpty())
        assertEquals(listOf(5), plan.cuts(AFTER_BLUR, 5, 9).map { it.drawIndex() })
        assertTrue(plan.cuts(AFTER_BLUR, 0, 5).isEmpty())
    }

    @Test
    fun frostIncludesCoincidentDimmerInEitherRegistrationOrder() {
        for (dimmerFirst in listOf(false, true)) {
            val plan = GuiBoundaryPlan()
            if (dimmerFirst) plan.addDimmer(AFTER_BLUR, 5)
            plan.addFrost(BEFORE_BLUR, 4)
            if (!dimmerFirst) plan.addDimmer(AFTER_BLUR, 5)
            val cuts = plan.cuts(BEFORE_BLUR, 0, 5)
            assertEquals(listOf(4, 5), cuts.map { it.drawIndex() })
            assertTrue(cuts.all { it.operation() == GuiBoundaryPlan.Operation.FULL_SEGMENT })
            assertTrue(plan.cuts(AFTER_BLUR, 5, 9).isEmpty())
        }
    }

    @Test
    fun frostAtRangeStartAndAdjacentCutsMerge() {
        val plan = GuiBoundaryPlan()
        plan.addFrost(AFTER_BLUR, 5)
        plan.addFrost(AFTER_BLUR, 6)
        assertEquals(listOf(5, 6, 7), plan.cuts(AFTER_BLUR, 5, 8).map { it.drawIndex() })
    }

    @Test
    fun resetDropsCutsAndFirstDimmerLatch() {
        val plan = GuiBoundaryPlan()
        plan.addFrost(BEFORE_BLUR, 1)
        plan.addDimmer(AFTER_BLUR, 5)
        plan.reset()
        assertTrue(plan.cuts(BEFORE_BLUR, 0, 10).isEmpty())
        assertTrue(plan.cuts(AFTER_BLUR, 0, 10).isEmpty())
        plan.addDimmer(BEFORE_BLUR, 3)
        assertEquals(listOf(3), plan.cuts(BEFORE_BLUR, 0, 10).map { it.drawIndex() })
    }
}
