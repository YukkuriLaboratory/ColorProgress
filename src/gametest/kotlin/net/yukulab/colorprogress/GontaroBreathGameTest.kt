package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.AreaEffectCloud
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.registry.ModEntities

class GontaroBreathGameTest {
    @GameTest
    fun statusImpactCreatesColoredLingeringCloud(helper: GameTestHelper) {
        impact(helper, BossPhase.GREEN) { cloud, player ->
            val contents = checkNotNull(cloud.get(DataComponents.POTION_CONTENTS))
            val effect = contents.allEffects.single()
            check(effect.effect == MobEffects.HUNGER && effect.amplifier == 0)
            check(contents.color == BossPhase.GREEN.dye.textureDiffuseColor and 0xFFFFFF)
            check(player.hasEffect(MobEffects.HUNGER))
        }
    }

    @GameTest
    fun orangeBreathIgnites(helper: GameTestHelper) {
        impact(helper, BossPhase.ORANGE) { _, player -> check(player.remainingFireTicks > 0) }
    }

    @GameTest
    fun lightBlueBreathFreezes(helper: GameTestHelper) {
        impact(helper, BossPhase.LIGHT_BLUE) { _, player -> check(player.ticksFrozen == player.ticksRequiredToFreeze) }
    }

    @GameTest
    fun magentaUsesInstantDamageTwo(helper: GameTestHelper) {
        impact(helper, BossPhase.MAGENTA) { cloud, player ->
            val effect = checkNotNull(cloud.get(DataComponents.POTION_CONTENTS)).allEffects.single()
            check(effect.effect == MobEffects.INSTANT_DAMAGE && effect.amplifier == 1)
            check(player.health == 14f) { "Instant damage II cloud should deal six damage, got ${player.health}" }
        }
    }

    @GameTest
    fun blockImpactLingersWithoutHarmingMobs(helper: GameTestHelper) {
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 30, 1))
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        player.setPos(boss.x + 8, boss.eyeY, boss.z)
        val breath = checkNotNull(boss.fireBreathAt(player))
        val wall = BlockPos.containing(boss.x + 3, boss.eyeY, boss.z)
        helper.level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState())
        breath.shoot(1.0, 0.0, 0.0, 0.8f, 0f)
        repeat(10) { if (!breath.isRemoved) breath.tick() }
        check(breath.isRemoved)
        val cloud = helper.level.getEntitiesOfClass(AreaEffectCloud::class.java, breath.boundingBox.inflate(3.0)).single()
        val mob = helper.spawn(EntityTypes.ZOMBIE, BlockPos(1, 3, 1))
        mob.setPos(cloud.position())
        val latePlayer = helper.makeMockPlayer(GameType.SURVIVAL)
        latePlayer.setPos(cloud.position())
        helper.level.addFreshEntity(latePlayer)
        repeat(20) {
            cloud.tickCount++
            cloud.tick()
        }
        check(latePlayer.hasEffect(MobEffects.HUNGER))
        check(!mob.hasEffect(MobEffects.HUNGER))
        repeat(180) {
            cloud.tickCount++
            cloud.tick()
        }
        check(cloud.isRemoved)
        latePlayer.discard()
        helper.level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState())
        helper.succeed()
    }

    @GameTest
    fun redAndNonSurvivalTargetsDoNotFire(helper: GameTestHelper) {
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 30, 1))
        boss.setPhase(BossPhase.RED.number)
        check(boss.fireBreathAt(helper.makeMockPlayer(GameType.SURVIVAL)) == null)
        boss.setPhase(BossPhase.GREEN.number)
        listOf(GameType.CREATIVE, GameType.SPECTATOR, GameType.ADVENTURE).forEach {
            check(boss.fireBreathAt(helper.makeMockPlayer(it)) == null)
        }
        helper.succeed()
    }

    private fun impact(helper: GameTestHelper, phase: BossPhase, verify: (AreaEffectCloud, Player) -> Unit) {
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 30, 1))
        boss.setPhase(phase.number)
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        player.setPos(boss.x + 5, boss.eyeY - 0.5, boss.z)
        helper.level.addFreshEntity(player)
        val breath = checkNotNull(boss.fireBreathAt(player))
        check(breath.owner === boss && breath.deltaMovement.length() > 0.0)
        // Drive real movement/collision deterministically without player gravity between ticks.
        repeat(20) {
            if (!breath.isRemoved) {
                breath.tickCount++
                breath.tick()
            }
        }
        check(breath.isRemoved) { "Breath did not collide with its target" }
        val cloud = helper.level.getEntitiesOfClass(AreaEffectCloud::class.java, player.boundingBox.inflate(3.0)).single()
        check(cloud.boundingBox.intersects(player.boundingBox)) {
            "Impact missed player: cloud=${cloud.position()} box=${cloud.boundingBox}, player=${player.position()} box=${player.boundingBox}"
        }
        repeat(20) {
            cloud.tickCount++
            cloud.tick()
        }
        verify(cloud, player)
        player.discard()
        cloud.discard()
        helper.succeed()
    }
}
