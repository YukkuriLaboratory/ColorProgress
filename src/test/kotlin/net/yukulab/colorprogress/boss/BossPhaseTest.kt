package net.yukulab.colorprogress.boss

import net.minecraft.SharedConstants
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class BossPhaseTest {
    companion object {
        @BeforeAll
        @JvmStatic
        fun beforeAll() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    @Test
    fun `phase table follows encounter order and resolves every registry id`() {
        val colors = listOf(
            "GREEN", "WHITE", "MAGENTA", "PINK", "RED", "GRAY", "ORANGE", "LIGHT_GRAY",
            "YELLOW", "BROWN", "CYAN", "LIGHT_BLUE", "LIME", "BLUE", "PURPLE", "BLACK",
        )
        val mobs = listOf(
            listOf("zombie", "bogged"), listOf("skeleton", "ghast"), listOf("shulker", "endermite"),
            listOf("zombified_piglin", "zoglin"), emptyList(), listOf("camel_husk"),
            listOf("guardian", "pufferfish"), listOf("iron_golem", "silverfish"), listOf("blaze", "bee"),
            listOf("ravager", "pillager"), listOf("cave_spider", "drowned"), listOf("vex", "stray"),
            listOf("creeper", "slime"), listOf("illusioner", "phantom"), listOf("enderman", "witch"),
            listOf("wither_skeleton", "piglin_brute", "vindicator"),
        )
        val effects = listOf(
            "poison", "levitation", "instant_damage", null, null, "infested", null, "slowness",
            "mining_fatigue", "weakness", "hunger", null, "nausea", "darkness", "blindness", "wither",
        )
        assertEquals(colors, BossPhase.entries.map { it.dye.name })
        assertEquals((1..16).toList(), BossPhase.entries.map { it.number })
        BossPhase.entries.forEachIndexed { index, phase ->
            assertEquals(mobs[index], phase.summons.map { it.entityTypeId.path })
            assertEquals(effects[index]?.let { Identifier.withDefaultNamespace(it) }, phase.breathEffect?.effectId)
            assertTrue((phase.skyTintColor and 255) <= (phase.dye.textureDiffuseColor and 255) / 2)
            fun checkSummon(summon: BossSummon) {
                assertTrue(BuiltInRegistries.ENTITY_TYPE.containsKey(summon.entityTypeId), "$summon")
                assertTrue(summon.countMultiplier >= 1)
                assertTrue(summon.countDivisor >= 1)
                summon.passengers.forEach(::checkSummon)
            }
            phase.summons.forEach(::checkSummon)
            phase.breathEffect?.effectId?.let { assertTrue(BuiltInRegistries.MOB_EFFECT.containsKey(it)) }
        }
    }

    @Test
    fun `special spawn and breath behavior is declarative`() {
        assertEquals(listOf(BossPhase.RED), BossPhase.entries.filter { it.tntFlood })
        assertTrue(BossPhase.RED.summons.isEmpty())
        assertNull(BossPhase.RED.breathEffect)
        assertEquals(BreathEffect.ClearStatusEffects, BossPhase.PINK.breathEffect)
        assertEquals(BreathEffect.Ignite, BossPhase.ORANGE.breathEffect)
        assertEquals(BreathEffect.Freeze, BossPhase.LIGHT_BLUE.breathEffect)
        assertEquals(1, (BossPhase.MAGENTA.breathEffect as BreathEffect.Status).amplifier)
        assertEquals(1, (BossPhase.BLACK.breathEffect as BreathEffect.Status).amplifier)
        assertEquals(1, (BossPhase.GREEN.breathEffect as BreathEffect.Status).amplifier)
        assertEquals(1, (BossPhase.CYAN.breathEffect as BreathEffect.Status).amplifier)
        assertEquals(1, (BossPhase.LIGHT_GRAY.breathEffect as BreathEffect.Status).amplifier)
        assertEquals(1, (BossPhase.YELLOW.breathEffect as BreathEffect.Status).amplifier)
        assertEquals(120, (BossPhase.LIME.breathEffect as BreathEffect.Status).durationTicks)
        assertEquals(DyeColor.MAGENTA, BossPhase.MAGENTA.summons.first().flags.shulkerColor)
        assertTrue(BossPhase.LIME.summons.first().flags.charged)
        assertEquals(6, BossPhase.LIME.summons.last().flags.slimeSize)
        assertTrue(BossPhase.CYAN.summons.last().flags.trident)
        val camel = BossPhase.GRAY.summons.single()
        assertEquals("camel_husk", camel.entityTypeId.path)
        assertEquals(listOf("husk", "parched"), camel.passengers.map { it.entityTypeId.path })
        assertTrue(camel.passengers.first().flags.ironSpear)
        assertTrue(BossPhase.GREEN.summons.all { it.passengers.isEmpty() })
        listOf(BossPhase.LIGHT_GRAY, BossPhase.YELLOW, BossPhase.PURPLE).forEach { phase ->
            assertTrue(phase.summons.any { it.flags.hostile })
        }
    }

    @Test
    fun `small and flying summon multipliers are explicit and limited to their species`() {
        val multiplied = BossPhase.entries.flatMap { it.summons }.filter { it.countMultiplier != 1 }
            .associate { it.entityTypeId.path to it.countMultiplier }
        assertEquals(
            mapOf("endermite" to 5, "silverfish" to 5, "pufferfish" to 5, "bee" to 5, "vex" to 3, "phantom" to 2),
            multiplied,
        )
        val divided = BossPhase.entries.flatMap { it.summons }.filter { it.countDivisor != 1 }
            .associate { it.entityTypeId.path to it.countDivisor }
        assertEquals(mapOf("illusioner" to 2), divided)
        assertTrue(BossPhase.GRAY.summons.single().passengers.all { it.countMultiplier == 1 && it.countDivisor == 1 })
    }
}
