package net.yukulab.colorprogress

import net.fabricmc.fabric.api.gametest.v1.GameTest
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.projectile.arrow.Arrow
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.boss.BossPhase
import net.yukulab.colorprogress.boss.BossTntWaves
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.bossdim.ModBossDimension
import net.yukulab.colorprogress.entity.ColorBrushEffectEntity
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState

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
        val column = (2..arena.maxY).associate { BlockPos(8, it, 8) to arena.getBlockState(BlockPos(8, it, 8)) }
        try {
            column.keys.forEach { arena.setBlock(it, Blocks.AIR.defaultBlockState(), 3) }
            arena.setBlock(BlockPos(8, 2, 8), Blocks.STONE.defaultBlockState(), 3)
            state.fightActive = false
            state.bossContentUnlocked = true
            state.defeatedOnce = false
            state.exitPortalPos = null
            action(arena, state)
        } finally {
            state.fightActive = false
            state.currentPhase = 1
            state.phaseCumulativeDamage = 0f
            state.summonAliveIds = emptySet()
            state.awaitingReentry = false
            state.bossContentUnlocked = unlocked
            state.defeatedOnce = defeated
            state.exitPortalPos = exit
            state.tntWavesSpawned = waves
            BossFightController.discardTrackedRewards(arena)
            arena.allEntities.toList().filter { it.uuid !in previous }.forEach { it.discard() }
            column.forEach { (pos, block) -> arena.setBlock(pos, block, 3) }
        }
        helper.succeed()
    }

    private fun win(arena: ServerLevel, state: BossFightState): Vec3 {
        BossFightController.start(arena.server)
        val boss = arena.allEntities.filterIsInstance<GontaroEntity>().single { !it.isRemoved }
        val position = boss.position()
        repeat(16) {
            state.summonAliveIds.forEach { arena.getEntity(it)?.discard() }
            state.summonAliveIds = emptySet()
            // This fixture skips defeated summons; skip all completed TNT waves too.
            if (state.currentPhase == BossPhase.RED.number) state.tntWavesSpawned = BossTntWaves.WAVE_COUNT
            val arrow = Arrow(EntityTypes.ARROW, arena)
            check(boss.hurtServer(arena, boss.damageSources().arrow(arrow, null), 1000f))
        }
        check(!state.fightActive && state.defeatedOnce && boss.isRemoved)
        return position
    }

    private fun brushes(arena: ServerLevel) = arena.allEntities.filterIsInstance<ItemEntity>().filter {
        !it.isRemoved && BuiltInRegistries.ITEM.getKey(it.item.item) == brushId
    }

    private fun portals(arena: ServerLevel) = (2..arena.maxY).map { BlockPos(8, it, 8) }.filter {
        arena.getBlockState(it).`is`(ModBlocks.TORII_PORTAL)
    }

    @GameTest
    fun firstVictoryDropsBrushAndReturnPortal(helper: GameTestHelper) = encounter(helper) { arena, state ->
        val position = win(arena, state)
        val drops = brushes(arena)
        check(drops.size == 1) { "First victory must drop exactly one brush entity; got ${drops.size}" }
        check(drops.single().item.count == 1 && drops.single().position() == position.add(-5.0, 0.0, 0.0))
        check(drops.single().deltaMovement == Vec3.ZERO)
        check(portals(arena) == listOf(BlockPos(8, 3, 8))) { "Return portal must use the first replaceable center position" }
        check(state.exitPortalPos == BlockPos(8, 3, 8))
        check(arena.getBlockState(BlockPos(8, 2, 8)).`is`(Blocks.STONE))
        val drop = drops.single()
        repeat(200) { drop.tick() }
        check(!drop.isRemoved && drop.level() === arena && arena.getEntity(drop.uuid) === drop) {
            "The reward must remain in the arena after it falls and settles"
        }
        check(drop.x == 3.0 && drop.z == 8.0 && drop.y >= 1.0 && drop.y < 1.5) {
            "The reward must settle on the arena floor away from the exit: ${drop.position()}"
        }
    }

    @GameTest
    fun secondVictoryDoesNotRepeatRewards(helper: GameTestHelper) = encounter(helper) { arena, state ->
        win(arena, state)
        val first = brushes(arena)
        check(first.size == 1) { "First victory must establish one brush before replay" }
        val exit = state.exitPortalPos
        check(portals(arena) == listOf(exit))
        win(arena, state)
        check(brushes(arena).map { it.uuid } == first.map { it.uuid }) { "Second victory must not drop another brush" }
        check(brushes(arena).single().item.count == 1)
        check(state.exitPortalPos == exit && portals(arena) == listOf(exit)) { "Second victory must not place another portal" }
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
            check(progress.grayscaleForced && progress.unlockedMask() == maskBefore) {
                "Using the brush must leave world color restoration under the host's control"
            }
        } finally {
            progress.setGrayscaleForced(forcedBefore)
            helper.level.allEntities.filterIsInstance<ColorBrushEffectEntity>()
                .filter { it.uuid !in existing }.toList().forEach { it.discard() }
        }
        helper.succeed()
    }
}
