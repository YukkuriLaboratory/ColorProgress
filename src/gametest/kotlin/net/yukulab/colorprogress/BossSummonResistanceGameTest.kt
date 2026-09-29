package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket
import net.minecraft.server.level.ClientInformation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.util.ProblemReporter
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.AreaEffectCloud
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.animal.bee.Bee
import net.minecraft.world.entity.animal.fish.Pufferfish
import net.minecraft.world.entity.monster.Creeper
import net.minecraft.world.entity.monster.cubemob.Slime
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.storage.TagValueInput
import net.minecraft.world.level.storage.TagValueOutput
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossSummonSpawner
import net.yukulab.colorprogress.boss.SummonFlags
import net.yukulab.colorprogress.bossdim.ModBossDimension
import java.util.UUID

class BossSummonResistanceGameTest {
    private fun inArena(helper: GameTestHelper, action: (ServerLevel) -> Unit) = helper.whenBossArenaReady {
        val arena = checkNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val previous = arena.allEntities.map { it.uuid }.toSet()
        try {
            action(arena)
        } finally {
            arena.allEntities.toList().filter { it.uuid !in previous }.forEach {
                if (it is Slime && it.isDeadOrDying) it.setSize(1, false)
                it.discard()
            }
        }
        helper.succeed()
    }

    private fun pufferfish(level: ServerLevel, tagged: Boolean): Pufferfish =
        checkNotNull(EntityTypes.PUFFERFISH.create(level, EntitySpawnReason.EVENT)).also {
            if (tagged) it.addTag(BossSummonSpawner.SUMMON_TAG)
            it.setPos(0.0, 8.0, 0.0)
            it.isNoAi = true
            it.isNoGravity = true
            check(level.addFreshEntity(it))
        }

    private fun creeper(arena: ServerLevel, tagged: Boolean, powered: Boolean = true): Creeper =
        checkNotNull(EntityTypes.CREEPER.create(arena, EntitySpawnReason.EVENT)).also {
            BossSummonSpawner.applyFlags(it, SummonFlags(charged = powered), arena)
            if (tagged) it.addTag(BossSummonSpawner.SUMMON_TAG)
            it.setPos(3.0, 4.0, 0.0)
            it.isNoAi = true
            it.isNoGravity = true
            it.deltaMovement = Vec3.ZERO
            check(arena.addFreshEntity(it))
        }

    private fun slime(arena: ServerLevel, tagged: Boolean): Slime =
        checkNotNull(EntityTypes.SLIME.create(arena, EntitySpawnReason.EVENT)).also {
            it.setSize(6, true)
            if (tagged) it.addTag(BossSummonSpawner.SUMMON_TAG)
            it.setPos(3.0, 4.0, 0.0)
            it.isNoAi = true
            it.isNoGravity = true
            it.deltaMovement = Vec3.ZERO
            check(arena.addFreshEntity(it))
        }

    @GameTest
    fun summonedPufferfishSurvivesRealDryAirTicksButCanBeKilled(helper: GameTestHelper) = inArena(helper) { arena ->
        val protected = pufferfish(arena, true)
        val ordinary = pufferfish(arena, false)
        val outside = pufferfish(helper.level, true)
        outside.setPos(Vec3.atCenterOf(helper.absolutePos(BlockPos(1, 4, 1))))
        try {
            repeat(3) {
                for (fish in listOf(protected, ordinary, outside).filter { it.isAlive }) {
                    fish.damageCooldownTime = 0
                    fish.airSupply = -19
                    fish.baseTick()
                }
            }
            check(protected.health == protected.maxHealth) { "Tagged arena pufferfish took water-outside drowning damage" }
            check(!ordinary.isAlive && !outside.isAlive) { "Normal and non-arena fish must still suffocate" }
            check(protected.hurtServer(arena, protected.damageSources().generic(), 10f) && !protected.isAlive)
        } finally {
            outside.discard()
        }
    }

    private fun bee(level: ServerLevel, tagged: Boolean): Bee = checkNotNull(EntityTypes.BEE.create(level, EntitySpawnReason.EVENT)).also {
        if (tagged) it.addTag(BossSummonSpawner.SUMMON_TAG)
        it.setPos(0.0, 8.0, 0.0)
        it.isNoAi = true
        it.isNoGravity = true
        check(level.addFreshEntity(it))
    }

    @GameTest
    fun summonedBeesResistFireButRemainVulnerableToWaterAndCombat(helper: GameTestHelper) = inArena(helper) { arena ->
        val protected = bee(arena, true)
        val ordinary = bee(arena, false)
        val outside = bee(helper.level, true)
        val otherSummon = pufferfish(arena, true)
        try {
            check(protected.fireImmune() && !ordinary.fireImmune() && !outside.fireImmune() && !otherSummon.fireImmune())
            for (source in listOf(
                protected.damageSources().inFire(),
                protected.damageSources().onFire(),
                protected.damageSources().lava(),
            )) {
                protected.damageCooldownTime = 0
                check(!protected.hurtServer(arena, source, 4f) && protected.health == protected.maxHealth) {
                    "Summoned bee took fire damage from $source"
                }
            }
            protected.setRemainingFireTicks(40)
            protected.baseTick()
            check(protected.remainingFireTicks <= 0 && !protected.isOnFire && protected.health == protected.maxHealth)
            check(ordinary.hurtServer(arena, ordinary.damageSources().inFire(), 1f))
            check(outside.hurtServer(helper.level, outside.damageSources().inFire(), 1f))
            check(otherSummon.hurtServer(arena, otherSummon.damageSources().inFire(), 1f))
            check(protected.hurtServer(arena, protected.damageSources().drown(), 1f)) { "Water damage must remain effective" }
            protected.damageCooldownTime = 0
            check(protected.hurtServer(arena, protected.damageSources().generic(), 20f) && !protected.isAlive) {
                "Fire immunity must not prevent normal combat kills"
            }
        } finally {
            outside.discard()
        }
    }

    @GameTest
    fun externalExplosionIgnoresOnlyChargedAndSlimeSummons(helper: GameTestHelper) = inArena(helper) { arena ->
        val protectedCreeper = creeper(arena, true)
        val protectedSlime = slime(arena, true)
        val ordinaryCreeper = creeper(arena, false)
        val uncharged = creeper(arena, true, false)
        val ordinarySlime = slime(arena, false)
        val creeperHealth = protectedCreeper.health
        val slimeHealth = protectedSlime.health
        arena.explode(null, 0.0, 4.0, 0.0, 4f, Level.ExplosionInteraction.NONE)
        check(protectedCreeper.health == creeperHealth && protectedSlime.health == slimeHealth)
        check(protectedCreeper.deltaMovement == Vec3.ZERO && protectedSlime.deltaMovement == Vec3.ZERO) {
            "Protected summons must ignore both explosion damage and knockback"
        }
        check(!ordinaryCreeper.isAlive && !uncharged.isAlive && ordinarySlime.health < ordinarySlime.maxHealth)
        check(ordinarySlime.deltaMovement.lengthSqr() > 0.0)
        check(protectedCreeper.hurtServer(arena, protectedCreeper.damageSources().generic(), 1000f))
        check(protectedSlime.hurtServer(arena, protectedSlime.damageSources().generic(), 1000f))
        check(!protectedCreeper.isAlive && !protectedSlime.isAlive)
    }

    private fun victim(arena: ServerLevel): ServerPlayer {
        val player = ServerPlayer(arena.server, arena, GameProfile(UUID.randomUUID(), "blast-target"), ClientInformation.createDefault())
        val connection = Connection(PacketFlow.SERVERBOUND)
        EmbeddedChannel(connection)
        player.connection = net.minecraft.server.network.ServerGamePacketListenerImpl(
            arena.server,
            connection,
            player,
            CommonListenerCookie.createInitial(player.gameProfile, false),
        )
        player.setGameMode(GameType.SURVIVAL)
        checkNotNull(player.getAttribute(Attributes.MAX_HEALTH)).baseValue = 200.0
        player.health = 200f
        player.setPos(8.0, 4.0, 0.0)
        arena.addNewPlayer(player)
        player.connection.handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket())
        check(player.connection.hasClientLoaded())
        return player
    }

    @GameTest
    fun chargedSummonSurvivesAndRearmsWithoutDeathEffects(helper: GameTestHelper) = inArena(helper) { arena ->
        val summoned = creeper(arena, true)
        summoned.setPos(0.0, 4.0, 0.0)
        summoned.addEffect(MobEffectInstance(MobEffects.OOZING, 1000))
        val target = victim(arena)
        val before = arena.allEntities.map { it.uuid }.toSet()
        summoned.ignite()
        repeat(30) { summoned.tick() }
        check(summoned.isAlive && !summoned.isRemoved && !summoned.isIgnited && summoned.getSwelling(1f) == 0f)
        check(summoned.health == summoned.maxHealth && target.health < 200f)
        check(arena.allEntities.none { it.uuid !in before && (it is AreaEffectCloud || it is Slime) }) {
            "A surviving creeper must not run lingering-cloud or on-death effects"
        }
        val afterFirstBlast = target.health
        repeat(100) {
            summoned.ignite()
            summoned.tick()
            check(summoned.getSwelling(1f) == 0f && target.health == afterFirstBlast) { "Explosion cooldown was bypassed" }
        }
        target.damageCooldownTime = 0
        summoned.ignite()
        repeat(30) { summoned.tick() }
        check(summoned.isAlive && target.health < afterFirstBlast) { "Summoned creeper must be able to attack again" }
        val saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, arena.registryAccess())
        summoned.saveWithoutId(saved)
        val reloaded = checkNotNull(EntityTypes.CREEPER.create(arena, EntitySpawnReason.EVENT))
        reloaded.load(TagValueInput.create(ProblemReporter.DISCARDING, arena.registryAccess(), saved.buildResult()))
        try {
            reloaded.ignite()
            repeat(30) { reloaded.tick() }
            check(reloaded.isAlive && reloaded.getSwelling(1f) == 0f) { "Reload must preserve the active cooldown" }
        } finally {
            reloaded.discard()
        }
    }

    @GameTest
    fun ordinaryAndUnchargedCreepersStillDieWhenTheyExplode(helper: GameTestHelper) = inArena(helper) { arena ->
        for ((tagged, powered) in listOf(false to true, true to false)) {
            val ordinary = creeper(arena, tagged, powered)
            ordinary.setPos(0.0, 4.0, 0.0)
            ordinary.ignite()
            repeat(30) { ordinary.tick() }
            check(ordinary.isRemoved && !ordinary.isAlive)
        }
    }
}
