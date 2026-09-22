package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.ExperienceOrb
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.animal.camel.CamelHusk
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.monster.skeleton.Parched
import net.minecraft.world.entity.monster.zombie.Husk
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.Enchantments
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.BossSummonSpawner
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModEntities
import net.yukulab.colorprogress.state.ColorProgressState

class BossSummonEquipmentGameTest {
    @GameTest
    fun allPhaseWeaponsArmorAndLootAreCorrect(helper: GameTestHelper) = withArena(helper) { arena, boss ->
        val expectedWeapons: Map<EntityType<*>, Item> = mapOf(
            EntityTypes.ZOMBIE to Items.DIAMOND_SWORD,
            EntityTypes.BOGGED to Items.BOW,
            EntityTypes.SKELETON to Items.BOW,
            EntityTypes.ZOMBIFIED_PIGLIN to Items.GOLDEN_SWORD,
            EntityTypes.HUSK to Items.IRON_SPEAR,
            EntityTypes.PARCHED to Items.BOW,
            EntityTypes.PILLAGER to Items.CROSSBOW,
            EntityTypes.DROWNED to Items.TRIDENT,
            EntityTypes.VEX to Items.IRON_SWORD,
            EntityTypes.STRAY to Items.BOW,
            EntityTypes.ILLUSIONER to Items.BOW,
            EntityTypes.WITHER_SKELETON to Items.STONE_SWORD,
            EntityTypes.PIGLIN_BRUTE to Items.GOLDEN_AXE,
            EntityTypes.VINDICATOR to Items.IRON_AXE,
        )
        val armoredSpecies: Set<EntityType<*>> = setOf(
            EntityTypes.ZOMBIE, EntityTypes.BOGGED, EntityTypes.SKELETON, EntityTypes.ZOMBIFIED_PIGLIN,
            EntityTypes.HUSK, EntityTypes.PARCHED, EntityTypes.DROWNED, EntityTypes.STRAY,
            EntityTypes.WITHER_SKELETON, EntityTypes.PIGLIN_BRUTE,
        )
        val armor = mapOf(
            EquipmentSlot.HEAD to Items.DIAMOND_HELMET,
            EquipmentSlot.CHEST to Items.DIAMOND_CHESTPLATE,
            EquipmentSlot.LEGS to Items.DIAMOND_LEGGINGS,
            EquipmentSlot.FEET to Items.DIAMOND_BOOTS,
        )
        val protection = arena.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION)
        val seenWeapons = mutableSetOf<EntityType<*>>()
        val seenArmor = mutableSetOf<EntityType<*>>()
        val killer = helper.makeMockServerPlayerInLevel()
        val progress = ColorProgressState.get(arena.server)
        val previouslyLocked = DyeColor.entries.filterNot { it in progress.unlocked }
        try {
            // Arena combat follows color completion. Piglin Brutes otherwise retain their yellow damage gate.
            previouslyLocked.forEach(progress::unlock)
            for (phase in BossPhase.entries.filterNot { it.tntFlood }) {
                val beforeLoot = arena.allEntities.filter { it is ItemEntity || it is ExperienceOrb }.map { it.uuid }.toSet()
                val summons = BossSummonSpawner.spawn(arena, boss, phase)
                try {
                    for (mob in summons.filterIsInstance<Mob>()) {
                        check(mob.isPersistenceRequired && BossSummonSpawner.SUMMON_TAG in mob.entityTags()) {
                            "$phase ${mob.type}: persistent=${mob.isPersistenceRequired}, tags=${mob.entityTags()}"
                        }
                        val weapon = expectedWeapons[mob.type]
                        if (weapon != null) {
                            check(mob.mainHandItem.`is`(weapon)) { "$phase ${mob.type} has ${mob.mainHandItem}, expected $weapon" }
                            check(mob.dropChances.byEquipment(EquipmentSlot.MAINHAND) == 0f) { "Summon weapons must have zero drop chance" }
                            seenWeapons += mob.type
                        } else {
                            check(mob.mainHandItem.isEmpty) { "${mob.type} should not receive a held weapon" }
                        }
                        for ((slot, item) in armor) {
                            val stack = mob.getItemBySlot(slot)
                            if (mob.type in armoredSpecies) {
                                check(stack.`is`(item)) { "${mob.type} needs diamond armor in $slot" }
                                check(stack.enchantments.getLevel(protection) == 2 && stack.enchantments.size() == 1) {
                                    "${mob.type} needs exactly Protection II in $slot"
                                }
                                check(mob.dropChances.byEquipment(slot) == 0f) { "${mob.type} armor can drop" }
                                seenArmor += mob.type
                            } else {
                                check(stack.isEmpty) { "${mob.type} must not receive invisible armor in $slot" }
                            }
                        }
                        if (weapon != null) {
                            val healthBefore = mob.health
                            val accepted = mob.hurtServer(arena, mob.damageSources().playerAttack(killer), 10000f)
                            check(accepted && !mob.isAlive) {
                                "$phase ${mob.type}: lethal player hit accepted=$accepted, health=$healthBefore -> ${mob.health}, " +
                                    "alive=${mob.isAlive}, removed=${mob.isRemoved}, invulnerable=${mob.isInvulnerable}"
                            }
                        }
                    }
                    val afterLoot = arena.allEntities.filter { it is ItemEntity || it is ExperienceOrb }.map { it.uuid }.toSet()
                    check(afterLoot == beforeLoot) { "$phase equipped summons dropped items or XP on a player kill" }
                } finally {
                    summons.asReversed().forEach { it.discard() }
                }
            }
            check(seenWeapons == expectedWeapons.keys) { "Not all armed summon species were exercised" }
            check(seenArmor == armoredSpecies) { "Not all armored summon species were exercised" }
            println("ColorProgress summon equipment: armed=${seenWeapons.size}, armored=${seenArmor.size}, itemOrXpDrops=0")
        } finally {
            previouslyLocked.forEach(progress::removeUnlocked)
            arena.server.playerList.remove(killer)
        }
    }

    @GameTest
    fun grayCreatesCompleteOrderedCamelGroups(helper: GameTestHelper) = withArena(helper) { arena, boss ->
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        for (count in listOf(1, 3, 5)) {
            config.gontaro.summonCount = count
            val existingIds = arena.allEntities.map { it.uuid }.toSet()
            val summons = BossSummonSpawner.spawn(arena, boss, BossPhase.GRAY)
            try {
                check(summons.size == count * 3 && summons.map { it.uuid }.toSet().size == count * 3)
                check(summons.all { BossSummonSpawner.SUMMON_TAG in it.entityTags() && it is Mob && it.isPersistenceRequired })
                val camelHusks = summons.filterIsInstance<CamelHusk>()
                check(camelHusks.size == count)
                check(summons.filterIsInstance<Husk>().size == count && summons.filterIsInstance<Parched>().size == count)
                for (camel in camelHusks) {
                    val riders = camel.passengers
                    check(riders.size == 2 && riders[0] is Husk && riders[1] is Parched) { "Camel seats must contain Husk then Parched" }
                    val husk = riders[0] as Husk
                    val parched = riders[1] as Parched
                    check(husk.vehicle === camel && parched.vehicle === camel && camel.isMobControlled)
                    check(husk.position() == camel.position() && parched.position() == camel.position()) {
                        "Members of one group must be created at the same ring position"
                    }
                    check(camel.poseTime == minOf(arena.gameTime, 53L)) {
                        "Camel spawn initialization did not establish the full standing pose"
                    }
                    check(husk.mainHandItem.`is`(Items.IRON_SPEAR) && parched.mainHandItem.`is`(Items.BOW))
                    camel.positionRider(husk)
                    camel.positionRider(parched)
                    val frontPosition = camel.getPassengerRidingPosition(husk).subtract(husk.getVehicleAttachmentPoint(camel))
                    val rearPosition = camel.getPassengerRidingPosition(parched).subtract(parched.getVehicleAttachmentPoint(camel))
                    check(husk.position() == frontPosition) { "Husk is not positioned at the front seat" }
                    check(parched.position() == rearPosition) { "Parched is not positioned at the rear seat" }
                    check(husk.z > parched.z) { "Husk must occupy the front seat and Parched the rear seat" }
                }
                val taggedIds = arena.allEntities.filter {
                    it.uuid !in existingIds && BossSummonSpawner.SUMMON_TAG in it.entityTags()
                }.map { it.uuid }.toSet()
                check(taggedIds == summons.map { it.uuid }.toSet()) { "Every mount and rider must be returned and tracked" }
            } finally {
                summons.asReversed().forEach { it.discard() }
            }
        }
    }

    @GameTest
    fun greenZombiesRemainIndependent(helper: GameTestHelper) = withArena(helper) { arena, boss ->
        val summons = BossSummonSpawner.spawn(arena, boss, BossPhase.GREEN)
        check(summons.size == 2 && summons.all { it.vehicle == null && it.passengers.isEmpty() })
        check(summons.map { it.type }.toSet() == setOf(EntityTypes.ZOMBIE, EntityTypes.BOGGED))
    }

    private fun withArena(helper: GameTestHelper, action: (ServerLevel, GontaroEntity) -> Unit) = helper.whenBossArenaReady {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val previousCount = config.gontaro.summonCount
        val existingIds = arena.allEntities.map { it.uuid }.toSet()
        val boss = GontaroEntity(ModEntities.GONTARO, arena)
        boss.setPos(0.5, 7.0, 0.5)
        check(arena.addFreshEntity(boss)) { "Equipment test could not add its boss fixture" }
        try {
            config.gontaro.summonCount = 1
            action(arena, boss)
        } finally {
            config.gontaro.summonCount = previousCount
            arena.allEntities.filter { it.uuid !in existingIds }.toList().asReversed().forEach { it.discard() }
        }
        helper.succeed()
    }
}
