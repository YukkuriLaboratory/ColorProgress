package net.yukulab.colorprogress.altar

import me.shedaniel.autoconfig.AutoConfig
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.levelgen.Heightmap
import net.yukulab.colorprogress.MOD_ID
import net.yukulab.colorprogress.ModConfig
import net.yukulab.colorprogress.registry.ModBlocks
import net.yukulab.colorprogress.state.ColorProgressState
import org.slf4j.LoggerFactory
import kotlin.math.abs
import kotlin.math.max

private val logger = LoggerFactory.getLogger(MOD_ID)

/**
 * Places the one-time altar at the overworld spawn point of a newly created world.
 */
object SpawnAltarPlacer {
    private val OFFSETS: List<BlockPos> = buildList {
        add(BlockPos.ZERO)
        for (radius in 1..2) {
            for (dx in -radius..radius) {
                for (dz in -radius..radius) {
                    if (max(abs(dx), abs(dz)) == radius) add(BlockPos(dx, 0, dz))
                }
            }
        }
    }

    fun register() {
        // SERVER_STARTED runs after loadLevel(), so setInitialSpawn has finalized the spawn position
        // of fresh worlds and prepareLevels has fully loaded the spawn chunks; ServerWorldEvents.LOAD
        // fires inside createLevels() before setInitialSpawn and would see a stale spawn position.
        ServerLifecycleEvents.SERVER_STARTED.register { server -> placeSpawnAltarIfNeeded(server) }
    }

    /**
     * Places the spawn altar when [ModConfig.placeAltarAtSpawn] is enabled and this world does not
     * record one yet ([ColorProgressState.isAltarPlaced]). Returns true if an altar was placed now.
     */
    fun placeSpawnAltarIfNeeded(server: MinecraftServer): Boolean {
        val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
        if (!config.placeAltarAtSpawn) return false
        val state = ColorProgressState.get(server)
        if (state.isAltarPlaced) return false
        val level = server.overworld()
        val pos = findSpawnAltarPos(level)
        if (pos == null) {
            logger.warn(
                "No suitable spot for the altar around the spawn point {}; retrying on the next server start",
                level.getRespawnData().pos(),
            )
            return false
        }
        level.setBlock(pos, ModBlocks.ALTAR.defaultBlockState(), Block.UPDATE_ALL)
        state.markAltarPlaced()
        logger.info("Placed the color progress altar at the world spawn ({}, {}, {})", pos.x, pos.y, pos.z)
        return true
    }

    /**
     * Searches for an altar position at (or near) the spawn point: top non-leaf surface + 1,
     * replaceable target block without fluid, on a solid non-fluid floor. Null when all candidate
     * offsets are unsuitable.
     */
    fun findSpawnAltarPos(level: ServerLevel): BlockPos? {
        val spawn = level.getRespawnData().pos()
        for (offset in OFFSETS) {
            val x = spawn.x + offset.x
            val z = spawn.z + offset.z
            val pos = BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z)
            if (isSuitable(level, pos)) return pos
        }
        return null
    }

    private fun isSuitable(level: ServerLevel, pos: BlockPos): Boolean {
        // Level.getHeight returns the min Y when the chunk is not loaded, so this also rejects
        // unloaded columns instead of sync-loading chunks.
        if (pos.y <= level.minY) return false
        if (!level.getFluidState(pos).isEmpty) return false
        if (!level.getBlockState(pos).canBeReplaced()) return false
        val floor = level.getBlockState(pos.below())
        return floor.blocksMotion() && floor.fluidState.isEmpty
    }
}
