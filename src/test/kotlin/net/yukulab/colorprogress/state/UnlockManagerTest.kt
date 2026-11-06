package net.yukulab.colorprogress.state

import net.minecraft.SharedConstants
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class UnlockManagerTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test
    fun `offer accepts distinct ids then unlocks at required count`() {
        val state = ColorProgressState()

        assertEquals(
            OfferResult.Accepted(DyeColor.RED, 1, 2),
            UnlockManager.offer(state, null, Identifier.parse("minecraft:red_wool"), DyeColor.RED, 2),
        )
        assertEquals(
            OfferResult.AlreadyOffered(DyeColor.RED),
            UnlockManager.offer(state, null, Identifier.parse("minecraft:red_wool"), DyeColor.RED, 2),
        )
        assertEquals(
            OfferResult.Unlocked(DyeColor.RED, 2, 2),
            UnlockManager.offer(state, null, Identifier.parse("minecraft:red_concrete"), DyeColor.RED, 2),
        )
        assertEquals(
            OfferResult.AlreadyUnlocked(DyeColor.RED),
            UnlockManager.offer(state, null, Identifier.parse("minecraft:red_terracotta"), DyeColor.RED, 2),
        )

        assertTrue(UnlockManager.isUnlocked(state, DyeColor.RED))
        assertFalse(UnlockManager.isUnlocked(state, DyeColor.BLUE))
        assertEquals(2, state.offered.getValue(DyeColor.RED).size)
    }

    @Test
    fun `offer stores the captured potion tint for the color`() {
        val state = ColorProgressState()
        val potion = Identifier.parse("minecraft:potion")

        UnlockManager.offer(state, null, potion, DyeColor.RED, 16, tint = 0xF82423)
        UnlockManager.offer(state, null, Identifier.parse("minecraft:red_wool"), DyeColor.RED, 16)

        assertEquals(0xF82423, state.offeredTints.getValue(DyeColor.RED).getValue(potion))
        assertFalse(state.offeredTints.getValue(DyeColor.RED).containsKey(Identifier.parse("minecraft:red_wool")))
    }
}
