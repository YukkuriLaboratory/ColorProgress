package net.yukulab.colorprogress.support

import net.minecraft.server.MinecraftServer
import net.yukulab.colorprogress.boss.BossFightState

/**
 * Fixtures that unlock all sixteen colors make the next joining mock player open the boss content, as the
 * completion of an older save does on JOIN. That flag is world state shared by every test, and an unlocked boss
 * spawns its idle boss in the arena, so such fixtures restore it with this guard.
 */
class BossContentGuard(private val server: MinecraftServer) {
    private val unlocked = BossFightState.get(server).bossContentUnlocked

    fun restore() {
        BossFightState.get(server).bossContentUnlocked = unlocked
    }
}
