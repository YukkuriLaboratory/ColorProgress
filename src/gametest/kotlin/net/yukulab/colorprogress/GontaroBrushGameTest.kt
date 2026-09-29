package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ClientInformation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.projectile.arrow.Arrow
import net.minecraft.world.level.GameType
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.GontaroBreathEntity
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
        // A defeat inside the action places the victory torii; without restoring it the arena floor test flakes.
        val returnVolume = ToriiStructure.volumePositions(ToriiStructure.RETURN_ANCHOR).associateWith(arena::getBlockState)
        // The controller spawns boss, brush and rewards below; leftover entities must not leak across tests.
        val previous = arena.allEntities.map { it.uuid }.toSet()
        try {
            // The controller ensures the brush alongside its boss on every combat tick.
            BossFightController.tick(arena.server)
            action(arena, state)
        } finally {
            state.bossContentUnlocked = unlocked
            state.defeatedOnce = defeated
            state.fightActive = false
            BossFightController.discardTrackedRewards(arena)
            arena.allEntities.toList().filter { it.uuid !in previous }.forEach { it.discard() }
            returnVolume.forEach { (pos, block) -> arena.setBlock(pos, block, 3) }
        }
        helper.succeed()
    }

    private fun brushes(arena: ServerLevel): List<GontaroBrushEntity> = arena.allEntities.filterIsInstance<GontaroBrushEntity>()

    private fun bosses(arena: ServerLevel): List<GontaroEntity> = arena.allEntities.filterIsInstance<GontaroEntity>().filter { it.isAlive }

    @GameTest
    fun breathLaunchesFromBrushPositionNotTheBossMouth(helper: GameTestHelper) = encounter(helper) { arena, state ->
        BossFightController.start(arena.server)
        state.summonAliveIds.forEach { arena.getEntity(it)?.discard() }
        state.summonAliveIds = emptySet()
        val boss = requireNotNull(bosses(arena).singleOrNull())
        val brush = requireNotNull(brushes(arena).singleOrNull()) { "Fight brush must exist while the encounter runs" }
        brush.tick()
        val mock = serverPlayer(arena)
        mock.setPos(boss.x + 6.0, boss.y + 1.0, boss.z)
        val breath = checkNotNull(boss.fireBreathAt(mock)) { "GREEN breath must launch" }
        try {
            check(breath.owner === boss && kotlin.math.abs(breath.deltaMovement.length() - 2.4) < 1.0e-5)
            val toBrush = breath.position().distanceTo(brush.position())
            val toMouth = breath.position().distanceTo(Vec3(boss.x, boss.eyeY, boss.z))
            check(toBrush < 0.5) { "Breath must launch at the orbiting brush, distance=$toBrush" }
            check(toMouth > 2.0) { "Breath must not launch from the boss mouth, distance=$toMouth" }
        } finally {
            arena.server.playerList.players.remove(mock)
            mock.discard()
        }
    }

    @GameTest
    fun arrowHitOnBrushPausesBreathUntilConfiguredTicksElapse(helper: GameTestHelper) = encounter(helper) { arena, state ->
        BossFightController.start(arena.server)
        state.summonAliveIds.forEach { arena.getEntity(it)?.discard() }
        state.summonAliveIds = emptySet()
        val brush = requireNotNull(brushes(arena).singleOrNull())
        val player = serverPlayer(arena)
        val playerList = arena.server.playerList.players
        try {
            check(!brush.hurtServer(arena, arena.damageSources().generic(), 1f)) {
                "Only projectile damage may pause breaths"
            }
            val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
            fun breaths(): Int = arena.allEntities.count { it is GontaroBreathEntity && !it.isRemoved }
            fun volleyAt(elapsed: Long): Boolean {
                state.phaseStartTick = arena.server.overworld().gameTime - elapsed
                BossFightController.tick(arena.server)
                val volley = breaths()
                arena.allEntities.toList().filterIsInstance<GontaroBreathEntity>().forEach { it.discard() }
                return volley > 0
            }
            // Anchored so elapsed % interval == 0 at the scheduled combat tick, without touching world time.
            check(volleyAt(100)) { "The default interval must fire a breath before any brush hit" }
            // Fire through the visible center of the billboard from outside the boss's hitbox.
            // Directly calling hurtServer would miss a mismatch between the sprite and the projectile hitbox.
            val boss = requireNotNull(bosses(arena).singleOrNull())
            val awayFromBoss = Vec3(brush.x - boss.x, 0.0, brush.z - boss.z).normalize()
            val visibleCenter = brush.position().add(0.0, GontaroBrushEntity.SPRITE_VERTICAL_OFFSET, 0.0)
            val arrow = Arrow(EntityTypes.ARROW, arena)
            arrow.setOwner(player)
            arrow.setPos(visibleCenter.add(awayFromBoss.scale(3.0)))
            arrow.shoot(-awayFromBoss.x, 0.0, -awayFromBoss.z, 4.0f, 0.0f)
            check(arena.addFreshEntity(arrow))
            arrow.tick()
            println(
                "ColorProgress brush arrow evidence: visibleCenter=$visibleCenter " +
                    "hitbox=${brush.boundingBox} paused=${brush.isBreathPaused()}",
            )
            check(brush.isBreathPaused()) { "An arrow through the visible brush center must pause breaths" }
            check(!volleyAt(100)) { "Suppressed volley must not fire while the stop window is open" }
            check(!volleyAt(200)) { "The stop window must cover its full configured span" }
            repeat(config.gontaro.breathStopTicks) { brush.tick() }
            check(!brush.isBreathPaused())
            check(volleyAt(300)) { "Breaths must resume after the stop window" }
        } finally {
            playerList.remove(player)
            player.discard()
        }
    }

    @GameTest
    fun repeatedBrushHitsRespectFixedPauseAndPostPauseCooldown(helper: GameTestHelper) = encounter(helper) { arena, state ->
        state.fightActive = true
        val brush = brushes(arena).single()
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config.gontaro
        val previousPause = config.breathStopTicks
        val previousCooldown = config.breathStopCooldownTicks
        try {
            config.breathStopTicks = 6
            config.breathStopCooldownTicks = 8
            val arrow = Arrow(EntityTypes.ARROW, arena)
            fun hit() = check(brush.hurtServer(arena, arena.damageSources().arrow(arrow, null), 1f))
            brush.tick()
            hit()
            val stoppedPosition = brush.position()
            val stoppedOrbit = brush.orbitTicks()
            repeat(2) { brush.tick() }
            hit()
            repeat(3) { brush.tick() }
            check(brush.isBreathPaused()) { "The configured six-tick stop must not finish early" }
            brush.tick()
            check(!brush.isBreathPaused()) { "A second hit must not extend the original six-tick stop" }
            check(brush.position() == stoppedPosition && brush.orbitTicks() == stoppedOrbit) {
                "The whole brush, including its bobbing, must stay stationary during the stop"
            }
            repeat(8) { elapsed ->
                hit()
                check(!brush.isBreathPaused()) { "Cooldown must reject interruption at tick $elapsed/8" }
                brush.tick()
            }
            check(brush.orbitTicks() == stoppedOrbit + 8) { "The brush orbit must resume during the cooldown" }
            hit()
            check(brush.isBreathPaused()) { "A projectile must interrupt the brush again after all cooldown ticks" }
            // A manually edited negative cooldown is treated as zero and can never permanently lock the brush.
            config.breathStopCooldownTicks = -1
            repeat(6) { brush.tick() }
            hit()
            check(brush.isBreathPaused()) { "Nonpositive cooldown must allow immediate re-interruption after the stop" }
            println("Gontaro brush interruption: stop=6, cooldown=8, no extension, orbit frozen/resumed, negative cooldown=0")
        } finally {
            config.breathStopTicks = previousPause
            config.breathStopCooldownTicks = previousCooldown
        }
    }

    @GameTest
    fun brushHitsSendSharedSoundAndParticlesEvenDuringPauseAndCooldown(helper: GameTestHelper) = encounter(helper) { arena, state ->
        state.fightActive = true
        val brush = brushes(arena).single()
        brush.tick()
        val channels = mutableListOf<EmbeddedChannel>()
        val shooter = serverPlayer(arena, channels)
        val observer = serverPlayer(arena, channels)
        val listeners = listOf(shooter, observer)
        val playerList = arena.server.playerList.players
        listeners.forEach { check(playerList.add(it)) }
        shooter.setPos(brush.x + 5.0, brush.y, brush.z)
        observer.setPos(brush.x + 24.0, brush.y, brush.z)
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config.gontaro
        val previousPause = config.breathStopTicks
        val previousCooldown = config.breathStopCooldownTicks
        try {
            config.breathStopTicks = 2
            config.breathStopCooldownTicks = 3
            channels.forEach(::receivedPackets)
            check(!brush.hurtServer(arena, arena.damageSources().generic(), 1f))
            check(channels.all { receivedPackets(it).isEmpty() }) { "Non-projectile damage must not send brush-hit effects" }
            val arrow = Arrow(EntityTypes.ARROW, arena)
            for (stage in listOf("initial", "paused", "cooldown")) {
                if (stage == "cooldown") repeat(2) { brush.tick() }
                check(brush.hurtServer(arena, arena.damageSources().arrow(arrow, shooter), 1f))
                check(brush.isBreathPaused() == (stage != "cooldown"))
                channels.forEachIndexed { index, channel ->
                    val packets = receivedPackets(channel)
                    val sound = packets.filterIsInstance<ClientboundSoundPacket>().single()
                    val particles = packets.filterIsInstance<ClientboundLevelParticlesPacket>().single()
                    check(sound.sound.unwrapKey().orElseThrow().identifier().toString() == "minecraft:block.amethyst_block.hit")
                    check(sound.source == SoundSource.HOSTILE && sound.volume == 2.0f && sound.pitch == 1.4f)
                    check(particles.particle() == ParticleTypes.CRIT && particles.count() == 16 && particles.alwaysShow())
                    check(
                        particles.x() == brush.x && particles.y() == brush.y + GontaroBrushEntity.SPRITE_VERTICAL_OFFSET &&
                            particles.z() == brush.z,
                    )
                    check(
                        kotlin.math.abs(sound.x - particles.x().toFloat()) <= 0.125f &&
                            kotlin.math.abs(sound.y - particles.y().toFloat()) <= 0.125f &&
                            kotlin.math.abs(sound.z - particles.z().toFloat()) <= 0.125f,
                    )
                    println("Gontaro brush hit: stage=$stage, listener=$index, sound=${sound.sound}, particles=${particles.count()}")
                }
            }
        } finally {
            config.breathStopTicks = previousPause
            config.breathStopCooldownTicks = previousCooldown
            listeners.forEach {
                playerList.remove(it)
                it.discard()
            }
            channels.forEach { it.finishAndReleaseAll() }
        }
    }

    private fun receivedPackets(channel: EmbeddedChannel): List<Any> {
        channel.runPendingTasks()
        val packets = mutableListOf<Any>()
        while (true) packets += channel.readOutbound<Any>() ?: break
        return packets
    }

    /** Same condensed server player recipe the combat game tests use. */
    private fun serverPlayer(arena: ServerLevel, channels: MutableList<EmbeddedChannel>? = null): ServerPlayer {
        val player =
            ServerPlayer(arena.server, arena, GameProfile(java.util.UUID.randomUUID(), "brushFighter"), ClientInformation.createDefault())
        val connection = Connection(PacketFlow.SERVERBOUND)
        val channel = EmbeddedChannel(connection)
        channels?.add(channel)
        player.connection = ServerGamePacketListenerImpl(
            arena.server,
            connection,
            player,
            CommonListenerCookie.createInitial(player.gameProfile, false),
        )
        player.setGameMode(GameType.SURVIVAL)
        player.setPos(-15.0, 2.0, -15.0)
        arena.addNewPlayer(player)
        player.connection.handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket())
        check(player.connection.hasClientLoaded())
        return player
    }

    @GameTest
    fun brushCompletesOneOrbitEveryTenSeconds(helper: GameTestHelper) = encounter(helper) { arena, _ ->
        val boss = requireNotNull(bosses(arena).singleOrNull())
        val brush = requireNotNull(brushes(arena).singleOrNull())
        brush.tick()
        val initial = brush.position().subtract(boss.position())
        for (quarter in 1..4) {
            repeat(50) { brush.tick() }
            val angle = quarter * Math.PI / 2.0
            val expectedX = initial.x * kotlin.math.cos(angle) - initial.z * kotlin.math.sin(angle)
            val expectedZ = initial.x * kotlin.math.sin(angle) + initial.z * kotlin.math.cos(angle)
            val actual = brush.position().subtract(boss.position())
            println("Gontaro brush orbit: ticks=${quarter * 50}, offset=$actual, expected=($expectedX,$expectedZ)")
            check(kotlin.math.abs(actual.x - expectedX) < 1.0e-6 && kotlin.math.abs(actual.z - expectedZ) < 1.0e-6) {
                "Brush must complete a quarter orbit every 50 ticks: quarter=$quarter, offset=$actual"
            }
        }
    }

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
