package net.yukulab.colorprogress.portal

import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.RandomSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.InsideBlockEffectApplier
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.portal.TeleportTransition
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.boss.BossFightState
import net.yukulab.colorprogress.bossdim.ModBossDimension

class ToriiPortalBlock(properties: Properties) : Block(properties) {
    override fun animateTick(state: BlockState, level: Level, pos: BlockPos, random: RandomSource) {
        for (i in 0 until 4) {
            val x = pos.x + random.nextDouble()
            val y = pos.y + random.nextDouble()
            val z = pos.z + random.nextDouble()
            val xa = (random.nextDouble() - 0.5) * 0.5
            val ya = (random.nextDouble() - 0.5) * 0.5
            val za = (random.nextDouble() - 0.5) * 0.5
            level.addParticle(ParticleTypes.PORTAL, x, y, z, xa, ya, za)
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
            Vec3(8.0, 2.0, 8.0)
        } else {
            Vec3.atBottomCenterOf(fight.entryPortalPos ?: destination.respawnData.pos())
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
    }
}
