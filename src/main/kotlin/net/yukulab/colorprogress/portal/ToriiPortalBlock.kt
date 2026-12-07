package net.yukulab.colorprogress.portal

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.DustParticleOptions
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.RandomSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.InsideBlockEffectApplier
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.EnumProperty
import net.minecraft.world.level.portal.TeleportTransition
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightController
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.bossdim.ModBossDimension

class ToriiPortalBlock(properties: Properties) : Block(properties) {
    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FACING)
    }

    override fun animateTick(state: BlockState, level: Level, pos: BlockPos, random: RandomSource) {
        val mist = DustParticleOptions(0x000000, 1.2f)
        for (i in 0 until 4) {
            val x = pos.x + random.nextDouble() * 1.3 - 0.15
            val y = pos.y + random.nextDouble() * 1.3 - 0.15
            val z = pos.z + random.nextDouble()
            val xa = (random.nextDouble() - 0.5) * 0.5
            val ya = (random.nextDouble() - 0.5) * 0.5
            val za = (random.nextDouble() - 0.5) * 0.5
            level.addParticle(mist, x, y, z, xa, ya, za)
        }
    }

    override fun entityInside(
        state: BlockState,
        level: Level,
        pos: BlockPos,
        entity: Entity,
        effectApplier: InsideBlockEffectApplier,
        isPrecise: Boolean,
    ) {
        if (level !is ServerLevel || !entity.isAlive || entity.isOnPortalCooldown) return
        val entering = level.dimension() == Level.OVERWORLD
        if (!entering && !ModBossDimension.isArena(level)) return
        val destination = level.server.getLevel(if (entering) ModBossDimension.KEY else Level.OVERWORLD) ?: return
        val fight = BossFightState.get(level.server)
        val target = if (entering) {
            // Derive the gate orientation from the live return structure (fallback NORTH for older saves).
            val facing = ToriiStructure.findFacing(destination, ToriiStructure.RETURN_ANCHOR) ?: Direction.NORTH
            Vec3.atBottomCenterOf(ToriiStructure.frontOf(ToriiStructure.RETURN_ANCHOR, facing))
        } else {
            val entry = fight.entryPortalPos
            val facing = entry?.let { ToriiStructure.findFacing(destination, it) }
            // An unfinished or unreachable gate keeps the old single-block arrival for older saves.
            val arrival = when {
                entry == null -> destination.respawnData.pos()
                facing == null -> entry
                else -> ToriiStructure.frontOf(entry, facing)
            }
            Vec3.atBottomCenterOf(arrival)
        }
        val transferred = entity.teleport(
            TeleportTransition(destination, target, Vec3.ZERO, entity.yRot, entity.xRot) { arrived ->
                arrived.setPortalCooldown(100)
                TeleportTransition.PLACE_PORTAL_TICKET.onTransition(arrived)
            },
        ) ?: return
        if (entering && fight.entryPortalPos == null && transferred.level() === destination) {
            fight.entryPortalPos = pos
        }
        // Walking through the gate is what starts a fight: the first one and every rematch. Nothing but the gate matters
        // (no brush, no earlier victory); a fight that is already running is left alone by start().
        if (entering && transferred is ServerPlayer && transferred.level() === destination) {
            BossFightController.start(level.server)
        }
    }

    companion object {
        /** Pass-through direction of the gate; the mist plane renders perpendicular to it. */
        val FACING: EnumProperty<Direction> = BlockStateProperties.HORIZONTAL_FACING
    }
}
