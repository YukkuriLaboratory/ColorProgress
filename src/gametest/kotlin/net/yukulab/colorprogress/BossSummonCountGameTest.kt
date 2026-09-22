package net.yukulab.colorprogress

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.item.PrimedTnt
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.BossSummonSpawner
import net.yukulab.colorprogress.boss.BossTntWaves
import net.yukulab.colorprogress.registry.ModEntities
import java.util.UUID

class BossSummonCountGameTest {
    @GameTest
    fun configuredCountAppliesToEachMagentaSpecies(helper: GameTestHelper) {
        verifySummons(helper, BossPhase.MAGENTA, count = 7, expected = 14) { entities ->
            check(entities.count { it.type == EntityTypes.SHULKER } == 7)
            check(entities.count { it.type == EntityTypes.ENDERMITE } == 7)
        }
    }

    @GameTest
    fun tntFloodUsesArenaPatternRegardlessOfConfig(helper: GameTestHelper) {
        verifySummons(helper, BossPhase.RED, count = 9, expected = BossTntWaves.positions(0).size) { entities ->
            check(entities.size >= 80) { "RED must cover most of the arena" }
            check(entities.all { it is PrimedTnt && it.fuse == BossTntWaves.FUSE_TICKS }) { "RED must summon primed TNT" }
            check(entities.all { it.y == BossTntWaves.DROP_HEIGHT })
        }
    }

    @GameTest
    fun defaultCountKeepsEightMagentaSummons(helper: GameTestHelper) {
        verifySummons(helper, BossPhase.MAGENTA, count = 4, expected = 8) { entities ->
            check(entities.count { it.type == EntityTypes.SHULKER } == 4)
            check(entities.count { it.type == EntityTypes.ENDERMITE } == 4)
        }
    }

    private fun verifySummons(helper: GameTestHelper, phase: BossPhase, count: Int, expected: Int, verify: (List<Entity>) -> Unit) {
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        val existingIds = helper.level.allEntities.map { it.uuid }.toSet()
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 30, 1))
        var ids = emptySet<UUID>()
        try {
            config.gontaro.summonCount = count
            ids = BossSummonSpawner.spawn(helper.level, boss, phase).map { it.uuid }.toSet()
            check(ids.size == expected) { "$phase returned ${ids.size} summon UUIDs, expected $expected" }
            val entities = helper.level.allEntities.filter { it.uuid in ids }.toList()
            check(entities.size == expected) { "$phase has ${entities.size} summons in the world, expected $expected" }
            check(entities.all { BossSummonSpawner.SUMMON_TAG in it.entityTags() }) { "Every summon must carry SUMMON_TAG" }
            val taggedIds = helper.level.allEntities.filter {
                it.uuid !in existingIds && BossSummonSpawner.SUMMON_TAG in it.entityTags()
            }.map { it.uuid }.toSet()
            check(taggedIds == ids) { "World summon tags must match the returned UUID set" }
            verify(entities)
        } finally {
            config.gontaro.summonCount = 4
            ids.forEach { helper.level.getEntity(it)?.discard() }
            // Also clean partial spawns if spawn() throws before returning its UUID set.
            helper.level.allEntities.filter {
                it.uuid !in existingIds && BossSummonSpawner.SUMMON_TAG in it.entityTags()
            }.toList().forEach { it.discard() }
            boss.discard()
        }
        helper.succeed()
    }
}
