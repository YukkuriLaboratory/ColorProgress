package net.yukulab.colorprogress

import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.ChunkPos
import net.yukulab.colorprogress.bossdim.ModBossDimension

/**
 * Runs [action] once the boss arena's entity sections are loaded and ticking.
 *
 * [overworldChunks] are resolved when the sequence starts, force-loaded in the test level and awaited the same way, for
 * tests whose entities arrive there during a single step (a teleport into a still-hidden section is not visible to
 * `getEntity` on the same tick). They are never unforced here for the reason documented in the portal fixture.
 */
internal fun GameTestHelper.whenBossArenaReady(overworldChunks: () -> Collection<ChunkPos> = { emptyList() }, action: () -> Unit) {
    val arena = requireNotNull(level.server.getLevel(ModBossDimension.KEY))
    var extraChunks = emptyList<ChunkPos>()
    startSequence().thenExecute {
        extraChunks = overworldChunks().toList()
        extraChunks.forEach { level.setChunkForced(it.x, it.z, true) }
    }.thenWaitUntil {
        // FULL chunks alone do not guarantee that newly added entities are accessible.
        val waitingFor = (-2..1).flatMap { x -> (-2..1).map { z -> ChunkPos(x, z) } }
            .filterNot(arena::areEntitiesActuallyLoadedAndTicking)
        val unforced = waitingFor.filterNot { arena.forceLoadedChunks.contains(it.pack()) }
        assertTrue(
            waitingFor.isEmpty(),
            "Arena entity sections must be loaded and ticking; waiting=$waitingFor, unforced=$unforced",
        )
        val waitingOverworld = extraChunks.filterNot(level::areEntitiesActuallyLoadedAndTicking)
        assertTrue(waitingOverworld.isEmpty(), "Overworld entity sections must be loaded and ticking; waiting=$waitingOverworld")
    }.thenExecute {
        try {
            action()
        } catch (failure: IllegalStateException) {
            fail(failure.message ?: "Encounter assertion failed")
        }
    }
}
