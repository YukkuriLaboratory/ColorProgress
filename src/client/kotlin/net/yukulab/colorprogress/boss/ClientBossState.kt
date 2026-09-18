package net.yukulab.colorprogress.boss

import net.minecraft.client.Minecraft
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.network.payload.BossPhaseS2CPayload

object ClientBossState {
    var phase: Int = 1
        private set
    var active: Boolean = false
        private set

    val inBossDim: Boolean
        get() = Minecraft.getInstance().player?.level()?.let(ModBossDimension::isArena) == true

    val skyTintColor: Int get() = BossPhase.entries[phase - 1].skyTintColor

    fun update(payload: BossPhaseS2CPayload) {
        phase = payload.phase
        active = payload.hp > 0f
    }

    fun reset() {
        phase = 1
        active = false
    }
}
