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
        } else {
            // Mirror the server pacing: full inversion until halfway to the color change,
            // dissolving exactly when the new sky takes over at SKY_REVEAL_TICKS.
            val reveal = BossFightController.SKY_REVEAL_TICKS
            val fade = reveal / 2
            if (transitionTicks <= fade) {
                1f
            } else {
                ((reveal - transitionTicks) / fade.toFloat()).coerceIn(0f, 1f)
            }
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
