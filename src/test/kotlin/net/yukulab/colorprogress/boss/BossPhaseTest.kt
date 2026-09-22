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
            listOf("zombified_piglin", "zoglin"), emptyList(), listOf("husk", "parched"),
            listOf("guardian", "pufferfish"), listOf("iron_golem", "silverfish"), listOf("blaze", "bee"),
            listOf("ravager", "pillager"), listOf("cave_spider", "drowned"), listOf("vex", "stray"),
            listOf("creeper"), listOf("illusioner", "phantom"), listOf("enderman", "witch"),
            listOf("wither_skeleton", "piglin_brute", "vindicator"),
        )
        val effects = listOf(
            "hunger", "levitation", "instant_damage", "unluck", null, "infested", null, "slowness",
            "mining_fatigue", "weakness", "poison", null, "nausea", "blindness", "darkness", "wither",
        )
        assertEquals(colors, BossPhase.entries.map { it.dye.name })
        assertEquals((1..16).toList(), BossPhase.entries.map { it.number })
        BossPhase.entries.forEachIndexed { index, phase ->
            assertEquals(mobs[index], phase.summons.map { it.entityTypeId.path })
            assertEquals(effects[index]?.let { Identifier.withDefaultNamespace(it) }, phase.breathEffect?.effectId)
            assertTrue((phase.skyTintColor and 255) <= (phase.dye.textureDiffuseColor and 255) / 2)
            phase.summons.forEach { summon ->
                assertTrue(BuiltInRegistries.ENTITY_TYPE.containsKey(summon.entityTypeId), "$summon")
                summon.flags.jockeyMountId?.let { assertTrue(BuiltInRegistries.ENTITY_TYPE.containsKey(it)) }
            }
            phase.breathEffect?.effectId?.let { assertTrue(BuiltInRegistries.MOB_EFFECT.containsKey(it)) }
        }
    }

    @Test
    fun `special spawn and breath behavior is declarative`() {
        assertEquals(listOf(BossPhase.RED), BossPhase.entries.filter { it.tntFlood })
        assertTrue(BossPhase.RED.summons.isEmpty())
        assertNull(BossPhase.RED.breathEffect)
        assertEquals(BreathEffect.Ignite, BossPhase.ORANGE.breathEffect)
        assertEquals(BreathEffect.Freeze, BossPhase.LIGHT_BLUE.breathEffect)
        assertEquals(1, (BossPhase.MAGENTA.breathEffect as BreathEffect.Status).amplifier)
        assertEquals(1, (BossPhase.BLACK.breathEffect as BreathEffect.Status).amplifier)
        assertEquals(DyeColor.MAGENTA, BossPhase.MAGENTA.summons.first().flags.shulkerColor)
        assertTrue(BossPhase.LIME.summons.single().flags.charged)
        assertTrue(BossPhase.CYAN.summons.last().flags.trident)
        assertEquals(Identifier.withDefaultNamespace("camel_husk"), BossPhase.GRAY.summons.last().flags.jockeyMountId)
        listOf(BossPhase.LIGHT_GRAY, BossPhase.YELLOW, BossPhase.PURPLE).forEach { phase ->
            assertTrue(phase.summons.any { it.flags.hostile })
        }
    }
}
