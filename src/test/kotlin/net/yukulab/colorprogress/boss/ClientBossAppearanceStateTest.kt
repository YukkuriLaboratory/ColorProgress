package net.yukulab.colorprogress.boss

import net.yukulab.colorprogress.network.payload.BossAppearanceS2CPayload
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.util.UUID

class ClientBossAppearanceStateTest {
    @AfterEach
    fun reset() = ClientBossAppearanceState.reset()

    @Test
    fun `phase changes and removal remain scoped to their boss`() {
        val first = UUID.randomUUID()
        val second = UUID.randomUUID()
        ClientBossAppearanceState.update(BossAppearanceS2CPayload(first, BossPhase.BROWN.number))
        ClientBossAppearanceState.update(BossAppearanceS2CPayload(second, BossPhase.BLACK.number))
        assertEquals(BossPhase.BROWN, ClientBossAppearanceState.phaseFor(first))
        ClientBossAppearanceState.update(BossAppearanceS2CPayload(first, BossPhase.CYAN.number))
        assertEquals(BossPhase.CYAN, ClientBossAppearanceState.phaseFor(first))
        assertEquals(BossPhase.BLACK, ClientBossAppearanceState.phaseFor(second))
        ClientBossAppearanceState.update(BossAppearanceS2CPayload(first, 0))
        assertNull(ClientBossAppearanceState.phaseFor(first))
        assertEquals(BossPhase.BLACK, ClientBossAppearanceState.phaseFor(second))
        assertNull(ClientBossAppearanceState.phaseFor(UUID.randomUUID()))
    }

    @Test
    fun `disconnect reset removes all appearances`() {
        val ids = List(2) { UUID.randomUUID() }
        ids.forEach { ClientBossAppearanceState.update(BossAppearanceS2CPayload(it, BossPhase.BROWN.number)) }
        ClientBossAppearanceState.reset()
        ids.forEach { assertNull(ClientBossAppearanceState.phaseFor(it)) }
    }
}
