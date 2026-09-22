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
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.registry.ModEntities
import java.util.UUID

class BossSummonCountGameTest {
    @GameTest
    fun configuredMultipliersCoverSmallAndFlyingSummons(helper: GameTestHelper) = helper.whenBossArenaReady {
        val cases: List<Triple<BossPhase, EntityType<*>, Int>> = listOf(
            Triple(BossPhase.MAGENTA, EntityTypes.ENDERMITE, 5),
            Triple(BossPhase.ORANGE, EntityTypes.PUFFERFISH, 5),
            Triple(BossPhase.LIGHT_GRAY, EntityTypes.SILVERFISH, 5),
            Triple(BossPhase.YELLOW, EntityTypes.BEE, 5),
            Triple(BossPhase.LIGHT_BLUE, EntityTypes.VEX, 3),
            Triple(BossPhase.BLUE, EntityTypes.PHANTOM, 3),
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

    private fun verifySummons(helper: GameTestHelper, phase: BossPhase, count: Int, expected: Int, verify: (List<Entity>) -> Unit) {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val previousCount = config.gontaro.summonCount
        val existingIds = arena.allEntities.map { it.uuid }.toSet()
        val boss = GontaroEntity(ModEntities.GONTARO, arena)
        boss.setPos(8.0, 7.0, 8.0)
        check(arena.addFreshEntity(boss))
        var ids = emptySet<UUID>()
        try {
            config.gontaro.summonCount = count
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
            ids.forEach { arena.getEntity(it)?.discard() }
            arena.allEntities.filter {
                it.uuid !in existingIds && BossSummonSpawner.SUMMON_TAG in it.entityTags()
            }.toList().forEach { it.discard() }
            boss.discard()
        }
    }
}
