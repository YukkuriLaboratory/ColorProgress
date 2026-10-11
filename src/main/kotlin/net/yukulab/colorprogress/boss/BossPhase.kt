package net.yukulab.colorprogress.boss

import net.minecraft.resources.Identifier
import net.minecraft.world.item.DyeColor

/** Spawn instructions only; conversion to entity state belongs to the encounter spawner. */
data class SummonFlags(
    val shulkerColor: DyeColor? = null,
    val charged: Boolean = false,
    val trident: Boolean = false,
    val hostile: Boolean = false,
    val ironSpear: Boolean = false,
    val slimeSize: Int? = null,
)

data class BossSummon(
    val entityTypeId: Identifier,
    val flags: SummonFlags = SummonFlags(),
    val countMultiplier: Int = 1,
    val countDivisor: Int = 1,
    val passengers: List<BossSummon> = emptyList(),
)

sealed interface BreathEffect {
    val effectId: Identifier? get() = null

    data class Status(override val effectId: Identifier, val amplifier: Int = 0, val durationTicks: Int = 100) : BreathEffect

    data object ClearStatusEffects : BreathEffect

    data object Ignite : BreathEffect

    /**
     * Freeze immediately and add one point of frost damage to the base breath hit.
     * The frozen meter starts at twice the vanilla maximum, so full freeze lingers
     * about twice as long after the player leaves the cloud (vanilla thaws at 2 ticks/s).
     */
    data object Freeze : BreathEffect
}

private fun summon(
    id: String,
    flags: SummonFlags = SummonFlags(),
    countMultiplier: Int = 1,
    countDivisor: Int = 1,
    passengers: List<BossSummon> = emptyList(),
): BossSummon = BossSummon(Identifier.withDefaultNamespace(id), flags, countMultiplier, countDivisor, passengers)

private fun status(id: String, amplifier: Int = 0, durationTicks: Int = 100): BreathEffect.Status =
    BreathEffect.Status(Identifier.withDefaultNamespace(id), amplifier, durationTicks)

enum class BossPhase(val dye: DyeColor, val summons: List<BossSummon>, val breathEffect: BreathEffect?, val tntFlood: Boolean = false) {
    GREEN(DyeColor.GREEN, listOf(summon("zombie"), summon("bogged")), status("poison", amplifier = 1)),
    WHITE(DyeColor.WHITE, listOf(summon("skeleton"), summon("ghast")), status("levitation", durationTicks = 80)),
    MAGENTA(
        DyeColor.MAGENTA,
        listOf(summon("shulker", SummonFlags(shulkerColor = DyeColor.MAGENTA)), summon("endermite", countMultiplier = 5)),
        status("instant_damage", amplifier = 1),
    ),
    PINK(DyeColor.PINK, listOf(summon("zombified_piglin"), summon("zoglin")), BreathEffect.ClearStatusEffects),
    RED(DyeColor.RED, emptyList(), null, tntFlood = true),
    GRAY(
        DyeColor.GRAY,
        listOf(
            summon(
                "camel_husk",
                passengers = listOf(summon("husk", SummonFlags(ironSpear = true)), summon("parched")),
            ),
        ),
        status("infested"),
    ),
    ORANGE(DyeColor.ORANGE, listOf(summon("guardian"), summon("pufferfish", countMultiplier = 5)), BreathEffect.Ignite),
    LIGHT_GRAY(
        DyeColor.LIGHT_GRAY,
        listOf(summon("iron_golem", SummonFlags(hostile = true)), summon("silverfish", countMultiplier = 5)),
        status("slowness", amplifier = 1),
    ),
    YELLOW(
        DyeColor.YELLOW,
        listOf(summon("blaze"), summon("bee", SummonFlags(hostile = true), countMultiplier = 5)),
        status("mining_fatigue", amplifier = 1),
    ),
    BROWN(DyeColor.BROWN, listOf(summon("ravager"), summon("pillager")), status("weakness")),
    CYAN(DyeColor.CYAN, listOf(summon("cave_spider"), summon("drowned", SummonFlags(trident = true))), status("hunger", amplifier = 1)),
    LIGHT_BLUE(DyeColor.LIGHT_BLUE, listOf(summon("vex", countMultiplier = 3), summon("stray")), BreathEffect.Freeze),
    LIME(
        DyeColor.LIME,
        listOf(summon("creeper", SummonFlags(charged = true)), summon("slime", SummonFlags(slimeSize = 6))),
        status("nausea", durationTicks = 120),
    ),
    BLUE(
        DyeColor.BLUE,
        listOf(summon("illusioner", countDivisor = 2), summon("phantom", countMultiplier = 2)),
        status("darkness"),
    ),
    PURPLE(DyeColor.PURPLE, listOf(summon("enderman", SummonFlags(hostile = true)), summon("witch")), status("blindness")),
    BLACK(DyeColor.BLACK, listOf(summon("wither_skeleton"), summon("piglin_brute"), summon("vindicator")), status("wither", amplifier = 1)),
    ;

    val number: Int get() = ordinal + 1

    // A darker background keeps both pale and dark supplied fur distinguishable.
    val skyTintColor: Int
        get() {
            val rgb = dye.textureDiffuseColor
            fun channel(shift: Int): Int = (rgb shr shift and 255) / 2
            return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
}
