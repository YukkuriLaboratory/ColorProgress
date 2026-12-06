package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.util.ProblemReporter
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.item.PrimedTnt
import net.minecraft.world.entity.monster.cubemob.Slime
import net.minecraft.world.level.storage.TagValueOutput
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.BossSummonSpawner
import net.yukulab.colorprogress.boss.BossTntWaves
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.BossArenaGeometry
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModEntities
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

class BossSummonCountGameTest {
    @GameTest
    fun guardianMultiplierOnlyScalesGuardiansAndRoundsDown(helper: GameTestHelper) = helper.whenBossArenaReady {
        val cases = listOf(
            Triple(4, 0.5, 2),
            Triple(4, 1.0, 4),
            Triple(4, 1.5, 6),
            Triple(3, 0.5, 1),
            Triple(3, 1.5, 4),
            Triple(1, 0.5, 0),
            Triple(4, 0.75, 3),
            Triple(4, -1.0, 2),
            Triple(4, 2.0, 6),
            Triple(4, Double.NaN, 4),
        )
        for ((count, multiplier, guardians) in cases) {
            verifySummons(helper, BossPhase.ORANGE, count, guardians + count * 5, multiplier) { entities ->
                check(entities.count { it.type == EntityTypes.GUARDIAN } == guardians) {
                    "Guardian multiplier $multiplier at base count $count must summon $guardians guardians"
                }
                check(entities.count { it.type == EntityTypes.PUFFERFISH } == count * 5) {
                    "Guardian multiplier must not change pufferfish count"
                }
            }
        }
        verifySummons(helper, BossPhase.GREEN, count = 4, expected = 8, guardianMultiplier = 1.5) { entities ->
            check(entities.count { it.type == EntityTypes.ZOMBIE } == 4)
            check(entities.count { it.type == EntityTypes.BOGGED } == 4)
        }
        helper.succeed()
    }

    @GameTest
    fun phaseMultiplierScalesOnlyItsOwnPhaseAndRoundsDown(helper: GameTestHelper) = helper.whenBossArenaReady {
        // GREEN (zombie + bogged) x1.5 at base 5 -> 7 each; other phases keep the default counts.
        verifySummons(
            helper,
            BossPhase.GREEN,
            count = 5,
            expected = 14,
            phaseMultipliers = unitMultipliers(green = 1.5),
        ) { entities ->
            check(entities.count { it.type == EntityTypes.ZOMBIE } == 7)
            check(entities.count { it.type == EntityTypes.BOGGED } == 7)
        }
        verifySummons(
            helper,
            BossPhase.WHITE,
            count = 5,
            expected = 10,
            phaseMultipliers = unitMultipliers(green = 1.5),
        ) { entities ->
            check(entities.count { it.type == EntityTypes.SKELETON } == 5)
            check(entities.count { it.type == EntityTypes.GHAST } == 5)
        }
        // Species multipliers are applied first: MAGENTA endermites 4 * 5 = 20, then x0.5 -> 10; shulkers 4 -> 2.
        verifySummons(
            helper,
            BossPhase.MAGENTA,
            count = 4,
            expected = 12,
            phaseMultipliers = unitMultipliers(magenta = 0.5),
        ) { entities ->
            check(entities.count { it.type == EntityTypes.SHULKER } == 2)
            check(entities.count { it.type == EntityTypes.ENDERMITE } == 10)
        }
        // A tiny multiplier never removes a species: minimum 1 each.
        verifySummons(
            helper,
            BossPhase.BROWN,
            count = 4,
            expected = 2,
            phaseMultipliers = unitMultipliers(brown = 0.1),
        ) { entities ->
            check(entities.count { it.type == EntityTypes.RAVAGER } == 1)
            check(entities.count { it.type == EntityTypes.PILLAGER } == 1)
        }
        helper.succeed()
    }

    @GameTest
    fun grayPhaseMultiplierScalesRiderGroupsAndKeepsMountPairing(helper: GameTestHelper) = helper.whenBossArenaReady {
        // Base 5 * 0.5 = 2 camel-husk groups, each with one husk and one parched rider.
        verifySummons(
            helper,
            BossPhase.GRAY,
            count = 5,
            expected = 6,
            phaseMultipliers = unitMultipliers(gray = 0.5),
        ) { entities ->
            val camels = entities.filter { it.type == EntityTypes.CAMEL_HUSK }
            val husks = entities.filter { it.type == EntityTypes.HUSK }
            val parched = entities.filter { it.type == EntityTypes.PARCHED }
            check(camels.size == 2 && husks.size == 2 && parched.size == 2) {
                "GRAY at 0.5 must summon 2 groups, got camels=${camels.size} husks=${husks.size} parched=${parched.size}"
            }
            for (camel in camels) {
                val riders = camel.passengers
                check(
                    riders.size == 2 && riders.count { it.type == EntityTypes.HUSK } == 1 &&
                        riders.count { it.type == EntityTypes.PARCHED } == 1,
                ) {
                    "Each camel husk must carry exactly one husk and one parched, got ${riders.map { it.type }}"
                }
            }
            check((husks + parched).all { it.vehicle?.type == EntityTypes.CAMEL_HUSK }) { "Every rider must be mounted on a camel husk" }
        }
        // Base 5 * 1.5 = 7 groups.
        verifySummons(
            helper,
            BossPhase.GRAY,
            count = 5,
            expected = 21,
            phaseMultipliers = unitMultipliers(gray = 1.5),
        ) { entities ->
            check(entities.count { it.type == EntityTypes.CAMEL_HUSK } == 7)
            check(entities.count { it.type == EntityTypes.HUSK } == 7 && entities.count { it.type == EntityTypes.PARCHED } == 7)
        }
        helper.succeed()
    }

    @GameTest
    fun phaseMultiplierStacksWithGuardianMultiplier(helper: GameTestHelper) = helper.whenBossArenaReady {
        // Guardians: floor(4 * 1.5 * 1.5) = 9; pufferfish only get the phase multiplier: floor(20 * 1.5) = 30.
        verifySummons(
            helper,
            BossPhase.ORANGE,
            count = 4,
            expected = 39,
            guardianMultiplier = 1.5,
            phaseMultipliers = unitMultipliers(orange = 1.5),
        ) { entities ->
            check(entities.count { it.type == EntityTypes.GUARDIAN } == 9)
            check(entities.count { it.type == EntityTypes.PUFFERFISH } == 30)
        }
        // The default phase multiplier keeps the legacy guardian result (1 * 0.5 -> 0).
        verifySummons(helper, BossPhase.ORANGE, count = 1, expected = 5, guardianMultiplier = 0.5) { entities ->
            check(entities.none { it.type == EntityTypes.GUARDIAN })
        }
        helper.succeed()
    }

    @GameTest
    fun tntFloodIgnoresPhaseMultipliers(helper: GameTestHelper) = helper.whenBossArenaReady {
        val everything = unitMultipliers(
            white = 10.0, orange = 10.0, magenta = 10.0, light_blue = 10.0, yellow = 10.0, lime = 10.0, pink = 10.0, gray = 10.0,
            light_gray = 10.0, cyan = 10.0, purple = 10.0, blue = 10.0, brown = 10.0, green = 10.0, black = 10.0,
        )
        verifySummons(
            helper,
            BossPhase.RED,
            count = 4,
            expected = BossTntWaves.positions(0).size,
            phaseMultipliers = everything,
        ) { entities ->
            check(entities.all { it is PrimedTnt }) { "RED must still summon only primed TNT" }
        }
        helper.succeed()
    }

    @GameTest
    fun configuredMultipliersCoverSmallAndFlyingSummons(helper: GameTestHelper) = helper.whenBossArenaReady {
        val cases: List<Triple<BossPhase, EntityType<*>, Int>> = listOf(
            Triple(BossPhase.MAGENTA, EntityTypes.ENDERMITE, 5),
            Triple(BossPhase.ORANGE, EntityTypes.PUFFERFISH, 5),
            Triple(BossPhase.LIGHT_GRAY, EntityTypes.SILVERFISH, 5),
            Triple(BossPhase.YELLOW, EntityTypes.BEE, 5),
            Triple(BossPhase.LIGHT_BLUE, EntityTypes.VEX, 3),
        )
        for (count in listOf(1, 3, 7)) {
            for ((phase, species, multiplier) in cases) {
                verifySummons(helper, phase, count, expected = count * (multiplier + 1)) { entities ->
                    check(entities.count { it.type == species } == count * multiplier) { "$phase did not multiply $species by $multiplier" }
                    check(entities.count { it.type != species } == count) { "$phase changed the companion species count" }
                }
            }
        }
        helper.succeed()
    }

    @GameTest
    fun blueSummonsHalfAsManyIllusionersRoundedDownAndTwiceAsManyPhantoms(helper: GameTestHelper) = helper.whenBossArenaReady {
        for ((count, illusioners, phantoms) in listOf(
            Triple(1, 0, 2),
            Triple(2, 1, 4),
            Triple(3, 1, 6),
            Triple(4, 2, 8),
            Triple(7, 3, 14),
        )) {
            verifySummons(helper, BossPhase.BLUE, count, expected = illusioners + phantoms) { entities ->
                check(entities.count { it.type == EntityTypes.ILLUSIONER } == illusioners) {
                    "BLUE must summon $illusioners illusioners for configured count $count, rounding down"
                }
                check(entities.count { it.type == EntityTypes.PHANTOM } == phantoms) {
                    "BLUE must summon $phantoms phantoms for configured count $count"
                }
            }
        }
        helper.succeed()
    }

    @GameTest
    fun tntFloodUsesArenaPatternRegardlessOfConfig(helper: GameTestHelper) = helper.whenBossArenaReady {
        for (count in listOf(1, 9)) {
            verifySummons(helper, BossPhase.RED, count, expected = BossTntWaves.positions(0).size) { entities ->
                check(entities.size >= 80) { "RED must cover most of the arena" }
                check(entities.all { it is PrimedTnt && it.fuse == BossTntWaves.FUSE_TICKS }) { "RED must summon primed TNT" }
                check(entities.all { it.y == BossTntWaves.DROP_HEIGHT })
            }
        }
        helper.succeed()
    }

    @GameTest
    fun defaultCountScalesMagentaSmallSummons(helper: GameTestHelper) = helper.whenBossArenaReady {
        verifySummons(helper, BossPhase.MAGENTA, count = 4, expected = 24) { entities ->
            check(entities.count { it.type == EntityTypes.SHULKER } == 4)
            check(entities.count { it.type == EntityTypes.ENDERMITE } == 20)
        }
        helper.succeed()
    }

    @GameTest
    fun limeIncludesConfiguredCountOfSizeFiveSlimes(helper: GameTestHelper) = helper.whenBossArenaReady {
        for (count in listOf(1, 4, 6)) {
            verifySummons(helper, BossPhase.LIME, count, expected = 2 * count) { entities ->
                check(entities.count { it.type == EntityTypes.CREEPER } == count)
                val slimes = entities.filterIsInstance<Slime>()
                check(slimes.size == count && slimes.all { it.size == 6 && it.health == 36f })
                for (slime in slimes) {
                    val output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, slime.level().registryAccess())
                    slime.saveWithoutId(output)
                    check(output.buildResult().getIntOr("Size", -1) == 5) { "LIME slime must save the requested NBT Size=5" }
                }
            }
        }
        helper.succeed()
    }

    @GameTest
    fun eachSpeciesSpansFullRingWithoutBoundaryCollisions(helper: GameTestHelper) = helper.whenBossArenaReady {
        val phases = listOf(BossPhase.MAGENTA, BossPhase.LIGHT_GRAY, BossPhase.YELLOW, BossPhase.WHITE, BossPhase.LIME)
        val center = BossArenaGeometry.CENTER_XZ
        for (count in listOf(3, 4, 7)) {
            for (phase in phases) {
                var previousPositions: Map<EntityType<*>, List<Pair<Double, Double>>>? = null
                repeat(2) {
                    verifySummons(helper, phase, count, phase.summons.sumOf { it.countMultiplier * count }) { entities ->
                        val species = entities.groupBy { it.type }
                        for ((type, group) in species) {
                            // Independent geometric checks catch contiguous species arcs and wall clamping.
                            val meanX = group.map { it.x }.average()
                            val meanZ = group.map { it.z }.average()
                            check(abs(meanX - center) <= 0.75 && abs(meanZ - center) <= 0.75) {
                                "$phase/$type must surround the arena center"
                            }
                            val angles = group.map { atan2(it.z - center, it.x - center) }.sorted()
                            for (index in angles.indices) {
                                val next = if (index == angles.lastIndex) angles.first() + 2 * PI else angles[index + 1]
                                check(abs(next - angles[index] - 2 * PI / group.size) <= 0.15) {
                                    "$phase/$type must have even angular gaps, got ${next - angles[index]}"
                                }
                            }
                            for (entity in group) {
                                val dx = entity.x - center
                                val dz = entity.z - center
                                check(abs(sqrt(dx * dx + dz * dz) - 10.0) <= 0.75)
                                check(BossArenaGeometry.contains(entity.boundingBox)) { "$type intersects an arena boundary" }
                                check(entity.level().getBlockCollisions(entity, entity.boundingBox).none()) {
                                    "$type at ${entity.position()} intersects a floor or wall block"
                                }
                            }
                        }
                        val positions = species.mapValues { (_, group) -> group.map { it.x to it.z }.sortedBy { it.first } }
                        previousPositions?.let { check(it == positions) { "$phase positions must be deterministic" } }
                        previousPositions = positions
                    }
                }
            }
        }
        helper.succeed()
    }

    /** Every phase at 1.0 unless named: these cases state their own multipliers instead of the release default of 4.0. */
    private fun unitMultipliers(
        white: Double = 1.0,
        orange: Double = 1.0,
        magenta: Double = 1.0,
        light_blue: Double = 1.0,
        yellow: Double = 1.0,
        lime: Double = 1.0,
        pink: Double = 1.0,
        gray: Double = 1.0,
        light_gray: Double = 1.0,
        cyan: Double = 1.0,
        purple: Double = 1.0,
        blue: Double = 1.0,
        brown: Double = 1.0,
        green: Double = 1.0,
        black: Double = 1.0,
    ) = ModConfig.GontaroBoss.PhaseSummonMultipliers(
        white, orange, magenta, light_blue, yellow, lime, pink, gray, light_gray, cyan, purple, blue, brown, green, black,
    )

    private fun verifySummons(
        helper: GameTestHelper,
        phase: BossPhase,
        count: Int,
        expected: Int,
        guardianMultiplier: Double = 1.0,
        phaseMultipliers: ModConfig.GontaroBoss.PhaseSummonMultipliers = unitMultipliers(),
        verify: (List<Entity>) -> Unit,
    ) {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val previousCount = config.gontaro.summonCount
        val previousGuardianMultiplier = config.gontaro.guardianSummonMultiplier
        val previousPhaseMultipliers = config.gontaro.phaseSummonMultipliers
        val existingIds = arena.allEntities.map { it.uuid }.toSet()
        val boss = GontaroEntity(ModEntities.GONTARO, arena)
        boss.setPos(BossArenaGeometry.CENTER_XZ, 7.0, BossArenaGeometry.CENTER_XZ)
        check(arena.addFreshEntity(boss))
        var ids = emptySet<UUID>()
        try {
            config.gontaro.summonCount = count
            config.gontaro.guardianSummonMultiplier = guardianMultiplier
            config.gontaro.phaseSummonMultipliers = phaseMultipliers
            ids = BossSummonSpawner.spawn(arena, boss, phase).map { it.uuid }.toSet()
            check(ids.size == expected) { "$phase returned ${ids.size} summon UUIDs, expected $expected" }
            val entities = arena.allEntities.filter { it.uuid in ids }.toList()
            check(entities.size == expected) { "$phase has ${entities.size} summons in the world, expected $expected" }
            check(entities.all { BossSummonSpawner.SUMMON_TAG in it.entityTags() }) { "Every summon must carry SUMMON_TAG" }
            check(entities.filterIsInstance<Mob>().all { it.isPersistenceRequired }) { "Every summon mob must persist" }
            val taggedIds = arena.allEntities.filter {
                it.uuid !in existingIds && BossSummonSpawner.SUMMON_TAG in it.entityTags()
            }.map { it.uuid }.toSet()
            check(taggedIds == ids) { "World summon tags must match the returned UUID set" }
            verify(entities)
        } finally {
            config.gontaro.summonCount = previousCount
            config.gontaro.guardianSummonMultiplier = previousGuardianMultiplier
            config.gontaro.phaseSummonMultipliers = previousPhaseMultipliers
            ids.forEach { arena.getEntity(it)?.discard() }
            arena.allEntities.filter {
                it.uuid !in existingIds && BossSummonSpawner.SUMMON_TAG in it.entityTags()
            }.toList().forEach { it.discard() }
            boss.discard()
        }
    }
}
