package net.yukulab.colorprogress

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ClientInformation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.InsideBlockEffectApplier
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.projectile.arrow.Arrow
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.border.WorldBorder
import net.minecraft.world.level.storage.ServerLevelData
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.BossTntWaves
import net.yukulab.colorprogress.boss.GontaroBrushEntity
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.entity.ColorBrushEffectEntity
import net.yukulab.colorprogress.portal.ToriiStructure
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState
import java.util.UUID

class ColorBrushGameTest {
    private val brushId = Identifier.fromNamespaceAndPath("colorprogress", "color_brush")

    private fun encounter(helper: GameTestHelper, action: (ServerLevel, BossFightState) -> Unit) =
        helper.whenBossArenaReady { readyEncounter(helper, action) }

    private fun readyEncounter(helper: GameTestHelper, action: (ServerLevel, BossFightState) -> Unit) {
        val arena = requireNotNull(helper.level.server.getLevel(ModBossDimension.KEY))
        val state = BossFightState.get(arena.server)
        val unlocked = state.bossContentUnlocked
        val defeated = state.defeatedOnce
        val exit = state.exitPortalPos
        val waves = state.tntWavesSpawned
        BossFightController.discardTrackedRewards(arena)
        brushes(arena).forEach { it.discard() }
        val previous = arena.allEntities.map { it.uuid }.toSet()
        val returnVolume = ToriiStructure.volumePositions(ToriiStructure.RETURN_ANCHOR).associateWith(arena::getBlockState)
        try {
            returnVolume.keys.forEach {
                arena.setBlock(it, (if (it.y == 0) Blocks.BEDROCK else Blocks.AIR).defaultBlockState(), 3)
            }
            arena.setBlock(ToriiStructure.RETURN_ANCHOR, Blocks.STONE.defaultBlockState(), 3)
            state.fightActive = false
            state.bossContentUnlocked = true
            state.defeatedOnce = false
            state.exitPortalPos = null
            action(arena, state)
        } finally {
            state.fightActive = false
            state.currentPhase = 1
            state.phaseCumulativeDamage = 0f
            state.transitionStage = 0
            state.summonAliveIds = emptySet()
            state.awaitingReentry = false
            state.bossContentUnlocked = unlocked
            state.defeatedOnce = defeated
            state.exitPortalPos = exit
            state.tntWavesSpawned = waves
            BossFightController.discardTrackedRewards(arena)
            arena.allEntities.toList().filter { it.uuid !in previous }.forEach { it.discard() }
            returnVolume.forEach { (pos, block) -> arena.setBlock(pos, block, 3) }
        }
        helper.succeed()
    }

    private fun win(arena: ServerLevel, state: BossFightState): Vec3 {
        BossFightController.start(arena.server)
        val boss = arena.allEntities.filterIsInstance<GontaroEntity>().single { !it.isRemoved }
        val player = ServerPlayer(arena.server, arena, GameProfile(UUID.randomUUID(), "victor"), ClientInformation.createDefault())
        val connection = Connection(PacketFlow.SERVERBOUND)
        val channel = EmbeddedChannel(connection)
        player.connection = ServerGamePacketListenerImpl(
            arena.server,
            connection,
            player,
            CommonListenerCookie.createInitial(player.gameProfile, false),
        )
        player.setGameMode(GameType.SURVIVAL)
        arena.addNewPlayer(player)
        player.connection.handleAcceptPlayerLoad(ServerboundPlayerLoadedPacket())
        val clock = arena.server.overworld().levelData as ServerLevelData
        val previousTime = clock.gameTime
        var dropPosition = Vec3.atBottomCenterOf(ToriiStructure.RETURN_ANCHOR.west(5))
        try {
            repeat(16) { phase ->
                state.summonAliveIds.forEach { arena.getEntity(it)?.discard() }
                state.summonAliveIds = emptySet()
                // This fixture skips defeated summons; skip all completed TNT waves too.
                if (state.currentPhase == BossPhase.RED.number) state.tntWavesSpawned = BossTntWaves.WAVE_COUNT
                val arrow = Arrow(EntityTypes.ARROW, arena)
                check(boss.hurtServer(arena, boss.damageSources().arrow(arrow, null), 1000f))
                if (state.transitionStage > 0) {
                    clock.setGameTime(state.transitionStartTick + BossFightController.TRANSITION_TICKS)
                    BossFightController.tick(arena.server)
                }
            }
            check(!state.fightActive && state.defeatedOnce && boss.isRemoved)
            return dropPosition
        } finally {
            player.discard()
            channel.finishAndReleaseAll()
            clock.setGameTime(previousTime)
        }
    }

    private fun brushes(arena: ServerLevel) = arena.allEntities.filterIsInstance<ItemEntity>().filter {
        !it.isRemoved && BuiltInRegistries.ITEM.getKey(it.item.item) == brushId
    }

    private fun portals(arena: ServerLevel) = ToriiStructure.volumePositions(ToriiStructure.RETURN_ANCHOR).filter {
        arena.getBlockState(it).`is`(ModBlocks.TORII_PORTAL)
    }.toSet()

    @GameTest
    fun firstVictoryDropsBrushAndReturnPortal(helper: GameTestHelper) = encounter(helper) { arena, state ->
        val position = win(arena, state)
        val drops = brushes(arena)
        check(drops.size == 1) { "First victory must drop exactly one brush entity; got ${drops.size}" }
        check(drops.single().item.count == 1 && drops.single().position() == position)
        check(drops.single().deltaMovement == Vec3.ZERO)
        val anchor = ToriiStructure.RETURN_ANCHOR
        check(anchor == BlockPos(0, 1, 0) && state.exitPortalPos == anchor) {
            "The return gate must start at the center of the arena floor"
        }
        check(portals(arena) == ToriiStructure.portalPositions(anchor).toSet() && portals(arena).size == 6)
        check(ToriiStructure.hasPortal(arena, anchor))
        check(arena.getBlockState(anchor.below()).`is`(Blocks.POLISHED_ANDESITE))
        check(arena.getBlockState(anchor.offset(-3, -1, -1)).`is`(Blocks.CHISELED_STONE_BRICKS))
        check(arena.getBlockState(anchor.west()).`is`(Blocks.CONCRETE.pick(DyeColor.BLACK))) { "Return portal needs its torii pillars" }
        check(arena.getBlockState(anchor.above(3)).`is`(Blocks.CONCRETE.pick(DyeColor.RED))) { "Return portal needs its red crossbeam" }
        check(arena.getBlockState(anchor.above(6)).`is`(Blocks.CONCRETE_SLAB.pick(DyeColor.BLACK))) { "Return portal needs its roof" }
        val drop = drops.single()
        repeat(200) { drop.tick() }
        check(!drop.isRemoved && drop.level() === arena && arena.getEntity(drop.uuid) === drop) {
            "The reward must remain in the arena after it falls and settles"
        }
        check(drop.x == position.x && drop.z == position.z && drop.y >= 1.0 && drop.y < 1.5) {
            "The reward must settle on the arena floor away from the exit: ${drop.position()}"
        }
    }

    @GameTest
    fun secondVictoryDropsAnotherBrushButNotAnotherPortal(helper: GameTestHelper) = encounter(helper) { arena, state ->
        win(arena, state)
        val first = brushes(arena)
        check(first.size == 1) { "First victory must establish one brush before replay" }
        val exit = state.exitPortalPos
        val gate = ToriiStructure.portalPositions(ToriiStructure.RETURN_ANCHOR).toSet()
        check(portals(arena) == gate)
        val structure = ToriiStructure.volumePositions(ToriiStructure.RETURN_ANCHOR).associateWith(arena::getBlockState)
        win(arena, state)
        val both = brushes(arena)
        check(both.size == 2 && both.all { it.item.count == 1 } && first.single().uuid in both.map { it.uuid }) {
            "Every victory drops exactly one more brush and keeps the one nobody picked up: ${both.map { it.item.count }}"
        }
        check(state.exitPortalPos == exit && portals(arena) == gate) { "Second victory must not place another portal" }
        check(structure.all { (pos, block) -> arena.getBlockState(pos) == block }) {
            "Second victory must preserve the entire return structure"
        }
    }

    @GameTest
    fun rejectedReturnStructureStillProvidesOneUsableExitAndReward(helper: GameTestHelper) = encounter(helper) { arena, state ->
        val border = arena.worldBorder
        val savedBorder = WorldBorder.Settings(border)
        val savedMaximum = border.absoluteMaxSize
        val savedEntry = state.entryPortalPos
        val overworld = arena.server.overworld()
        val anchor = ToriiStructure.RETURN_ANCHOR
        var traveler: Entity? = null
        try {
            // Centered on the reward drop so the border covers it while still rejecting the 8-wide torii.
            border.setCenter(-1.0, 0.0)
            border.size = 9.0
            state.entryPortalPos = null
            check(border.isWithinBounds(anchor) && ToriiStructure.prepare(arena, anchor) == null) {
                "The single exit must fit while the full torii crosses the border"
            }
            win(arena, state)
            val rewards = brushes(arena)
            check(rewards.size == 1 && rewards.single().item.count == 1)
            check(state.exitPortalPos == anchor && portals(arena) == setOf(anchor)) {
                "Rejected structure must leave one registered fallback portal"
            }
            val portal = arena.getBlockState(anchor)
            check(portal.`is`(ModBlocks.TORII_PORTAL) && !ToriiStructure.hasPortal(arena, anchor))
            val pig = checkNotNull(EntityTypes.PIG.create(arena, EntitySpawnReason.EVENT))
            traveler = pig
            pig.isNoAi = true
            pig.setNoGravity(true)
            pig.setPos(Vec3.atBottomCenterOf(anchor))
            check(arena.addFreshEntity(pig))
            portal.entityInside(arena, anchor, pig, InsideBlockEffectApplier.NOOP, true)
            val returned = checkNotNull(overworld.getEntity(pig.uuid)) { "Fallback exit must actually return entities to the overworld" }
            check(pig.isRemoved && returned.position() == Vec3.atBottomCenterOf(overworld.respawnData.pos()))
            check(returned.isOnPortalCooldown)
            win(arena, state)
            val later = brushes(arena)
            check(later.size == 2 && later.all { it.item.count == 1 } && rewards.single().uuid in later.map { it.uuid }) {
                "A later victory adds exactly one brush and no second fallback portal: ${later.map { it.item.count }}"
            }
            check(state.exitPortalPos == anchor && portals(arena) == setOf(anchor))
        } finally {
            traveler?.let {
                arena.getEntity(it.uuid)?.discard()
                overworld.getEntity(it.uuid)?.discard()
                if (!it.isRemoved) it.discard()
            }
            state.entryPortalPos = savedEntry
            border.setCenter(savedBorder.centerX(), savedBorder.centerZ())
            border.absoluteMaxSize = savedMaximum
            border.damagePerBlock = savedBorder.damagePerBlock()
            border.safeZone = savedBorder.safeZone()
            border.warningBlocks = savedBorder.warningBlocks()
            border.warningTime = savedBorder.warningTime()
            if (savedBorder.lerpTime() > 0L) {
                border.lerpSizeBetween(savedBorder.size(), savedBorder.lerpTarget(), savedBorder.lerpTime(), arena.gameTime)
            } else {
                border.size = savedBorder.size()
            }
        }
        check(WorldBorder.Settings(border) == savedBorder && border.absoluteMaxSize == savedMaximum) {
            "Fallback fixture must restore every border setting, including a pending size transition"
        }
    }

    @GameTest
    fun brushUseConsumesOne(helper: GameTestHelper) {
        check(BuiltInRegistries.ITEM.containsKey(brushId)) { "Color Brush must be registered" }
        val brush = requireNotNull(BuiltInRegistries.ITEM.getValue(brushId))
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        val stack = ItemStack(brush, 2)
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(BlockPos(1, 2, 1))))
        val existing = helper.level.allEntities.map { it.uuid }.toSet()
        val progress = ColorProgressState.get(helper.level.server)
        val forcedBefore = progress.grayscaleForced
        val maskBefore = progress.unlockedMask()
        try {
            progress.setGrayscaleForced(true)
            val result = brush.use(helper.level, player, InteractionHand.MAIN_HAND)
            check(stack.count == 1) { "Using the brush must consume exactly one item; got ${stack.count}" }
            check(result == InteractionResult.SUCCESS)
            val effect = helper.level.allEntities.filterIsInstance<ColorBrushEffectEntity>().single { it.uuid !in existing }
            check(effect.position() == player.position() && effect.getEffectAge() == 0)
            check(!progress.grayscaleForced) { "Using the brush must end the forced grayscale of the world" }
            check(progress.unlockedMask() == maskBefore) { "Using the brush must not change the true unlock mask" }
            // A second brush on a world that is already in color is still used up and changes nothing else.
            val again = brush.use(helper.level, player, InteractionHand.MAIN_HAND)
            check(again == InteractionResult.SUCCESS && stack.count == 0)
            check(!progress.grayscaleForced && progress.unlockedMask() == maskBefore)
        } finally {
            progress.setGrayscaleForced(forcedBefore)
            helper.level.allEntities.filterIsInstance<ColorBrushEffectEntity>()
                .filter { it.uuid !in existing }.toList().forEach { it.discard() }
        }
        helper.succeed()
    }
}
