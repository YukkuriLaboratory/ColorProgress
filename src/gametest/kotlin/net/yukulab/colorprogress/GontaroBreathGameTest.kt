package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.AreaEffectCloud
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBreathCloud
import net.yukulab.colorprogress.registry.ModEntities
import kotlin.math.abs

class GontaroBreathGameTest {
    @GameTest
    fun statusImpactCreatesColoredLingeringCloud(helper: GameTestHelper) {
        impact(helper, BossPhase.GREEN) { cloud, player ->
            val contents = checkNotNull(cloud.get(DataComponents.POTION_CONTENTS))
            val effect = contents.allEffects.single()
            check(effect.effect == MobEffects.POISON && effect.amplifier == 1)
            check(contents.color == BossPhase.GREEN.dye.textureDiffuseColor and 0xFFFFFF)
            check(player.getEffect(MobEffects.POISON)?.duration == 100)
            check(player.health == 14f)
        }
    }

    @GameTest
    fun whiteBreathLevitationLastsFourSeconds(helper: GameTestHelper) {
        impact(helper, BossPhase.WHITE) { cloud, player ->
            val effect = checkNotNull(cloud.get(DataComponents.POTION_CONTENTS)).allEffects.single()
            check(effect.effect == MobEffects.LEVITATION && effect.duration == 80)
            check(player.getEffect(MobEffects.LEVITATION)?.duration == 80) {
                "White breath must grant four seconds of levitation, leaving time before the next default breath"
            }
            check(player.health == 14f)
        }
    }

    @GameTest
    fun pinkBreathClearsAllStatusEffectsAndStillDealsSixDamage(helper: GameTestHelper) {
        impact(helper, BossPhase.PINK, preparePlayer = { player ->
            player.addEffect(MobEffectInstance(MobEffects.SPEED, 600, 0))
            player.addEffect(MobEffectInstance(MobEffects.SPEED, 200, 1))
            player.addEffect(MobEffectInstance(MobEffects.NIGHT_VISION, 600))
            player.addEffect(MobEffectInstance(MobEffects.POISON, 600))
            player.addEffect(MobEffectInstance(MobEffects.UNLUCK, 600))
            check(player.activeEffects.size == 4)
        }) { cloud, player ->
            check(checkNotNull(cloud.get(DataComponents.POTION_CONTENTS)).allEffects.none())
            check(player.activeEffects.isEmpty()) { "Pink breath must remove beneficial, harmful and hidden status effects" }
            check(!player.hasEffect(MobEffects.UNLUCK)) { "Pink breath must not apply unluck" }
            check(player.health == 14f) { "Clearing effects must retain six points of base breath damage" }
        }
    }

    @GameTest
    fun blueBreathAppliesDarkness(helper: GameTestHelper) {
        impact(helper, BossPhase.BLUE) { _, player ->
            check(player.hasEffect(MobEffects.DARKNESS) && !player.hasEffect(MobEffects.BLINDNESS))
            check(player.health == 14f)
        }
    }

    @GameTest
    fun purpleBreathAppliesBlindness(helper: GameTestHelper) {
        impact(helper, BossPhase.PURPLE) { _, player ->
            check(player.hasEffect(MobEffects.BLINDNESS) && !player.hasEffect(MobEffects.DARKNESS))
            check(player.health == 14f)
        }
    }

    @GameTest
    fun orangeBreathIgnites(helper: GameTestHelper) {
        impact(helper, BossPhase.ORANGE) { _, player ->
            check(player.remainingFireTicks > 0 && player.health == 14f)
        }
    }

    @GameTest
    fun lightBlueBreathFreezes(helper: GameTestHelper) {
        impact(helper, BossPhase.LIGHT_BLUE) { _, player ->
            check(player.ticksFrozen == player.ticksRequiredToFreeze * 2) {
                "Freeze must overfill the frozen meter so it lingers longer after leaving the cloud"
            }
            check(player.health == 13f) { "Freeze must immediately add one damage to six base damage" }
        }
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
        breath.shoot(1.0, 0.0, 0.0, 2.4f, 0f)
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
        check(latePlayer.hasEffect(MobEffects.POISON))
        check(!mob.hasEffect(MobEffects.POISON))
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

    @GameTest
    fun blackBreathAppliesWitherTwo(helper: GameTestHelper) {
        impact(helper, BossPhase.BLACK) { _, player ->
            check(player.getEffect(MobEffects.WITHER)?.amplifier == 1)
            check(player.health == 14f)
        }
    }

    @GameTest
    fun everyBreathDealsDragonDamageOnFirstContact(helper: GameTestHelper) {
        val position = helper.absolutePos(BlockPos(1, 3, 1))
        for (phase in BossPhase.entries.filter { it.breathEffect != null }) {
            val cloud = GontaroBreathCloud(ModEntities.GONTARO_BREATH_CLOUD, helper.level)
            cloud.configure(phase)
            cloud.setPos(position.x.toDouble(), position.y.toDouble(), position.z.toDouble())
            val player = helper.makeMockPlayer(GameType.SURVIVAL)
            player.setPos(cloud.position())
            helper.level.addFreshEntity(player)
            try {
                cloud.tickCount = 5
                cloud.tick()
                val expected = if (phase == BossPhase.LIGHT_BLUE) 13f else 14f
                check(player.health == expected) { "$phase must deal damage on first contact: ${player.health}" }
            } finally {
                player.discard()
                cloud.discard()
            }
        }
        helper.succeed()
    }

    @GameTest
    fun cloudUsesPerPlayerCooldownAndExpandedCircle(helper: GameTestHelper) {
        val position = helper.absolutePos(BlockPos(1, 3, 1))
        val cloud = GontaroBreathCloud(ModEntities.GONTARO_BREATH_CLOUD, helper.level)
        cloud.configure(BossPhase.GREEN)
        cloud.setPos(position.x.toDouble(), position.y.toDouble(), position.z.toDouble())
        fun player(offset: Double, mode: GameType = GameType.SURVIVAL): Player = helper.makeMockPlayer(mode).also {
            it.setPos(cloud.x + offset, cloud.y, cloud.z)
            helper.level.addFreshEntity(it)
        }
        val inside = player(4.4)
        val outside = player(4.6)
        val creative = player(0.0, GameType.CREATIVE)
        val late = player(4.6)
        val mob = helper.spawn(EntityTypes.ZOMBIE, BlockPos(1, 3, 1))
        mob.setPos(cloud.position())
        val mobHealth = mob.health
        try {
            cloud.tickCount = 5
            cloud.tick()
            check(inside.health == 14f && outside.health == 20f && creative.health == 20f)
            late.setPos(cloud.position())
            for (age in listOf(10, 15, 20)) {
                inside.damageCooldownTime = 0
                late.damageCooldownTime = 0
                cloud.tickCount = age
                cloud.tick()
                check(inside.health == 14f && late.health == 14f)
            }
            // 26.3 uses damageCooldownTime; invulnerableTime is a different entity counter.
            cloud.tickCount = 25
            cloud.tick()
            check(inside.health == 8f && late.health == 14f)
            late.damageCooldownTime = 0
            cloud.tickCount = 30
            cloud.tick()
            check(late.health == 8f)
            check(outside.health == 20f && creative.health == 20f && mob.health == mobHealth)
            check(!mob.hasEffect(MobEffects.POISON))
        } finally {
            listOf(inside, outside, creative, late, mob, cloud).forEach { it.discard() }
        }
        helper.succeed()
    }

    @GameTest
    fun breathDeathShowsConfiguredName(helper: GameTestHelper) {
        val position = helper.absolutePos(BlockPos(1, 3, 1))
        val cloud = GontaroBreathCloud(ModEntities.GONTARO_BREATH_CLOUD, helper.level)
        cloud.configure(BossPhase.GREEN)
        cloud.setPos(position.x.toDouble(), position.y.toDouble(), position.z.toDouble())
        helper.level.addFreshEntity(cloud)
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        player.setPos(cloud.position())
        helper.level.addFreshEntity(player)
        player.setHealth(1f)
        try {
            cloud.tickCount = 5
            cloud.tick()
            check(!player.isAlive) { "player must die from a full breath hit at one point of health" }
            val deathMessage = player.combatTracker.getDeathMessage().string
            check(!deathMessage.contains("colorprogress")) {
                "raw translation key leaked into death message: $deathMessage"
            }
            check(deathMessage.contains("Gontaro's Breath")) {
                "death message must name the breath: $deathMessage"
            }
        } finally {
            player.discard()
            cloud.discard()
        }
        helper.succeed()
    }

    private fun impact(
        helper: GameTestHelper,
        phase: BossPhase,
        preparePlayer: (Player) -> Unit = {},
        verify: (AreaEffectCloud, Player) -> Unit,
    ) {
        val boss = helper.spawn(ModEntities.GONTARO, BlockPos(1, 30, 1))
        boss.setPhase(phase.number)
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        player.setPos(boss.x + 5, boss.eyeY - 0.5, boss.z)
        helper.level.addFreshEntity(player)
        preparePlayer(player)
        val breath = checkNotNull(boss.fireBreathAt(player))
        check(breath.owner === boss && abs(breath.deltaMovement.length() - 2.4) < 1.0e-5)
        // Drive real movement/collision deterministically without player gravity between ticks.
        repeat(20) {
            if (!breath.isRemoved) {
                breath.tickCount++
                breath.tick()
            }
        }
        check(breath.isRemoved) { "Breath did not collide with its target" }
        val cloud = helper.level.getEntitiesOfClass(AreaEffectCloud::class.java, player.boundingBox.inflate(3.0)).single()
        check(cloud.radius == 4.5f) { "Breath radius should be 1.5 times the old radius" }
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
