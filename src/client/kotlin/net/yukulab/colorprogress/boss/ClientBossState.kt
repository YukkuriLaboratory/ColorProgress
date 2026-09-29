package net.yukulab.colorprogress.boss

import net.minecraft.client.Minecraft
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.network.payload.BossPhaseS2CPayload

object ClientBossState {
    var phase: Int = 1
        private set
    var active: Boolean = false
        private set

    var transitionTicks: Int = -1
        private set

    val inversionStrength: Float
        get() = if (!inBossDim || transitionTicks < 1) {
            0f
        } else if (transitionTicks <= 8) {
            1f
        } else {
            ((16 - transitionTicks) / 8f).coerceIn(0f, 1f)
        }

    val inBossDim: Boolean
        get() = Minecraft.getInstance().player?.level()?.let(ModBossDimension::isArena) == true

    val skyTintColor: Int get() = BossPhase.entries[phase - 1].skyTintColor

    fun update(payload: BossPhaseS2CPayload) {
        phase = payload.phase
        active = payload.hp > 0f || payload.transitionTicks >= 0
        transitionTicks = payload.transitionTicks
    }

    fun reset() {
        phase = 1
        active = false
        transitionTicks = -1
    }
}
