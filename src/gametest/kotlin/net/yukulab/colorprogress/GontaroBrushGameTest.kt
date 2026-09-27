package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.projectile.arrow.Arrow
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBrushEntity
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.portal.ToriiStructure

class GontaroBrushGameTest {
    private val brushId = Identifier.fromNamespaceAndPath("colorprogress", "color_brush")

    private fun encounter(helper: GameTestHelper, action: (ServerLevel, BossFightState) -> Unit) = helper.whenBossArenaReady {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val state = BossFightState.get(arena.server)
        val unlocked = state.bossContentUnlocked
        val defeated = state.defeatedOnce
        state.bossContentUnlocked = true
        state.defeatedOnce = false
        try {
            // The controller ensures the brush alongside its boss on every combat tick.
            BossFightController.tick(arena.server)
            action(arena, state)
        } finally {
            state.bossContentUnlocked = unlocked
            state.defeatedOnce = defeated
            state.fightActive = false
            BossFightController.discardTrackedRewards(arena)
        }
        helper.succeed()
    }

    private fun brushes(arena: ServerLevel): List<GontaroBrushEntity> = arena.allEntities.filterIsInstance<GontaroBrushEntity>()

    private fun bosses(arena: ServerLevel): List<GontaroEntity> = arena.allEntities.filterIsInstance<GontaroEntity>().filter { it.isAlive }

    @GameTest
    fun preFightBrushIsRainbowAndOrbits(helper: GameTestHelper) {
        encounter(helper) { arena, state ->
            check(!state.fightActive)
            val boss = requireNotNull(bosses(arena).singleOrNull()) { "Pre-fight boss must exist" }
            val brush = requireNotNull(brushes(arena).singleOrNull()) { "Pre-fight brush is missing" }
            check(brush.getColorState() == 0) { "Pre-fight brush must be rainbow, got ${brush.getColorState()}" }
            val angle = brush.orbitTicks() * (Math.PI * 2 / GontaroBrushEntity.ORBIT_PERIOD_TICKS)
            val expectedX = boss.x + kotlin.math.cos(angle) * GontaroBrushEntity.ORBIT_RADIUS
            val expectedZ = boss.z + kotlin.math.sin(angle) * GontaroBrushEntity.ORBIT_RADIUS
            check(kotlin.math.abs(brush.x - expectedX) < 0.2 && kotlin.math.abs(brush.z - expectedZ) < 0.2) {
                "Brush does not follow its orbit owner: (${brush.x}, ${brush.z}) vs ($expectedX, $expectedZ)"
            }
            val captured = brush.x to brush.z
            repeat(30) { brush.tick() }
            check(captured != (brush.x to brush.z)) { "Brush must keep orbiting the boss" }
        }
    }

    @GameTest
    fun brushColorFollowsFightPhases(helper: GameTestHelper) {
        encounter(helper) { arena, state ->
            val brush = requireNotNull(brushes(arena).singleOrNull())
            BossFightController.start(arena.server)
            state.summonAliveIds.forEach { arena.getEntity(it)?.discard() }
            state.summonAliveIds = emptySet()
            BossFightController.tick(arena.server)
            check(brushes(arena).size == 1) { "The controller must not duplicate the brush" }
            state.awaitingReentry = true
            val boss = requireNotNull(bosses(arena).single())
            for (phase in listOf(BossPhase.GREEN, BossPhase.ORANGE, BossPhase.PURPLE, BossPhase.BLACK)) {
                state.currentPhase = phase.number
                boss.setPhase(phase.number)
                brush.tick()
                check(brush.getColorState() == phase.number) {
                    "Brush color ${brush.getColorState()} must follow phase ${phase.number}"
                }
            }
            state.fightActive = false
            state.awaitingReentry = false
            brush.tick()
            check(brush.getColorState() == 0) { "Brush must return to rainbow when the fight stops" }
            BossFightController.tick(arena.server)
            check(brush.getColorState() == 0) { "Pre-fight brush must stay rainbow even while boss shows BLACK" }
        }
    }

    @GameTest
    fun defeatDropsBrushAtBrushPosition(helper: GameTestHelper) {
        encounter(helper) { arena, state ->
            BossFightController.start(arena.server)
            val boss = requireNotNull(bosses(arena).single())
            val brush = requireNotNull(brushes(arena).singleOrNull()) { "Brush must exist during the fight" }
            brush.tick()
            val dropX = brush.x
            val dropY = brush.y
            val dropZ = brush.z
            state.summonAliveIds = emptySet()
            state.currentPhase = 16
            state.phaseCumulativeDamage = 39f
            boss.health = 1f
            val arrow = Arrow(EntityTypes.ARROW, arena)
            boss.hurtServer(arena, boss.damageSources().arrow(arrow, null), 1000f)
            check(boss.isRemoved) { "Boss must be discarded after defeat" }
            check(brushes(arena).isEmpty()) { "Brush must vanish on defeat" }
            val drops = arena.allEntities.filterIsInstance<ItemEntity>().filter {
                !it.isRemoved && BuiltInRegistries.ITEM.getKey(it.item.item) == brushId
            }
            check(drops.size == 1) { "Exactly one brush drop expected, got ${drops.size}" }
            val drop = drops.single()
            check(kotlin.math.abs(drop.x - dropX) < 0.5 && kotlin.math.abs(drop.y - dropY) < 0.5 && kotlin.math.abs(drop.z - dropZ) < 0.5) {
                "Brush drop must fall where the brush hovered: (${drop.x}, ${drop.y}, ${drop.z}) vs ($dropX, $dropY, $dropZ)"
            }
            check(ToriiStructure.RETURN_ANCHOR.distToCenterSqr(drop.position()) >= 9.0) {
                "Brush drop must stay away from the return portal: ${drop.position()}"
            }
            check(!state.fightActive) { "The fight must end after the final blow" }
        }
    }
}
