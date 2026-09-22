package net.yukulab.colorprogress

import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.ChunkPos
import net.yukulab.colorprogress.bossdim.ModBossDimension

internal fun GameTestHelper.whenBossArenaReady(action: () -> Unit) {
    val arena = requireNotNull(level.server.getLevel(ModBossDimension.KEY))
    startSequence().thenWaitUntil {
        // FULL chunks alone do not guarantee that newly added entities are accessible.
        assertTrue(
            (-2..1).all { x -> (-2..1).all { z -> arena.areEntitiesActuallyLoadedAndTicking(ChunkPos(x, z)) } },
            "Arena entity sections must be loaded and ticking",
        )
    }.thenExecute {
        try {
            action()
        } catch (failure: IllegalStateException) {
            fail(failure.message ?: "Encounter assertion failed")
        }
    }
}
