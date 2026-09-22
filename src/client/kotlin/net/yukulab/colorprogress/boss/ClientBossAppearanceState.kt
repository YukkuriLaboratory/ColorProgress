package net.yukulab.colorprogress.boss

import net.yukulab.colorprogress.network.payload.BossAppearanceS2CPayload
import java.util.UUID

object ClientBossAppearanceState {
    private val phases = mutableMapOf<UUID, BossPhase>()

    fun phaseFor(bossId: UUID): BossPhase? = phases[bossId]

    fun update(payload: BossAppearanceS2CPayload) {
        if (payload.phase == 0) {
            phases.remove(payload.bossId)
        } else {
            phases[payload.bossId] = BossPhase.entries[payload.phase - 1]
        }
    }

    fun reset() = phases.clear()
}
