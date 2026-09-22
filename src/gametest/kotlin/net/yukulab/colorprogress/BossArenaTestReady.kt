package net.yukulab.colorprogress

import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.ChunkPos
import net.yukulab.colorprogress.bossdim.ModBossDimension

internal fun GameTestHelper.whenBossArenaReady(action: () -> Unit) {
    val arena = requireNotNull(level.server.getLevel(ModBossDimension.KEY))
    startSequence().thenWaitUntil {
        // FULL chunks alone do not guarantee that newly added entities are accessible.
        val waitingFor = (-2..1).flatMap { x -> (-2..1).map { z -> ChunkPos(x, z) } }
            .filterNot(arena::areEntitiesActuallyLoadedAndTicking)
        val unforced = waitingFor.filterNot { arena.forceLoadedChunks.contains(it.pack()) }
        assertTrue(
            waitingFor.isEmpty(),
            "Arena entity sections must be loaded and ticking; waiting=$waitingFor, unforced=$unforced",
        )
    }.thenExecute {
        try {
            action()
        } catch (failure: IllegalStateException) {
            fail(failure.message ?: "Encounter assertion failed")
        }
    }
}
