package net.yukulab.colorprogress.restriction

import net.yukulab.colorprogress.ModConfig

enum class RestrictionCategory(private val enabled: (ModConfig.Restrictions) -> Boolean) {
    CRAFTING(ModConfig.Restrictions::crafting),
    BLOCK_INTERACTION(ModConfig.Restrictions::blockInteraction),
    TOOL(ModConfig.Restrictions::tool),
    ATTACK(ModConfig.Restrictions::attack),
    CONSUME_USE(ModConfig.Restrictions::consumeUse),
    EQUIP(ModConfig.Restrictions::equip),
    FUEL(ModConfig.Restrictions::fuel),
    ENCHANT(ModConfig.Restrictions::enchant),
    TRADE(ModConfig.Restrictions::trade),
    PIGLIN(ModConfig.Restrictions::piglin),
    BOSS_DAMAGE(ModConfig.Restrictions::bossDamage),
    END_PORTAL(ModConfig.Restrictions::endPortal),
    NETHER_PORTAL(ModConfig.Restrictions::netherPortal),
    ;

    fun isEnabled(config: ModConfig): Boolean = enabled(config.restrictions)
}
