package net.yukulab.colorprogress.bossdim

import com.mojang.serialization.MapCodec
import net.minecraft.core.BlockPos
import net.minecraft.core.Holder
import net.minecraft.core.HolderLookup
import net.minecraft.server.level.WorldGenRegion
import net.minecraft.world.level.LevelHeightAccessor
import net.minecraft.world.level.NoiseColumn
import net.minecraft.world.level.StructureManager
import net.minecraft.world.level.WorldGenLevel
import net.minecraft.world.level.biome.Biome
import net.minecraft.world.level.biome.BiomeManager
import net.minecraft.world.level.biome.FixedBiomeSource
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.ChunkAccess
import net.minecraft.world.level.chunk.ChunkGenerator
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.level.levelgen.RandomState
import net.minecraft.world.level.levelgen.blending.Blender
import net.minecraft.world.level.levelgen.structure.StructureSet
import java.util.concurrent.CompletableFuture
import java.util.stream.Stream

class BossArenaChunkGenerator(private val biome: Holder<Biome>) : ChunkGenerator(FixedBiomeSource(biome)) {
    override fun codec(): MapCodec<out ChunkGenerator> = CODEC

    override fun createState(sets: HolderLookup<StructureSet>, random: RandomState, seed: Long): ChunkGeneratorStructureState =
        ChunkGeneratorStructureState.createForFlat(random, seed, biomeSource, Stream.empty())

    override fun fillFromNoise(
        blender: Blender,
        random: RandomState,
        structures: StructureManager,
        chunk: ChunkAccess,
    ): CompletableFuture<ChunkAccess> {
        val floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG)
        val surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG)
        val pos = BlockPos.MutableBlockPos()
        for (x in 0..15) {
            for (z in 0..15) {
                val worldX = chunk.pos.minBlockX + x
                val worldZ = chunk.pos.minBlockZ + z
                val top = if (isWall(worldX, worldZ)) HEIGHT - 1 else MIN_Y
                for (y in MIN_Y..top) {
                    val state = stateAt(worldX, y, worldZ)
                    if (!state.isAir) {
                        chunk.setBlockState(pos.set(x, y, z), state)
                        floor.update(x, y, z, state)
                        surface.update(x, y, z, state)
                    }
                }
            }
        }
        return CompletableFuture.completedFuture(chunk)
    }

    override fun getBaseHeight(x: Int, z: Int, type: Heightmap.Types, height: LevelHeightAccessor, random: RandomState): Int {
        for (y in minOf(HEIGHT - 1, height.maxY) downTo maxOf(MIN_Y, height.minY)) {
            if (type.isOpaque.test(stateAt(x, y, z))) return y + 1
        }
        return height.minY
    }

    override fun getBaseColumn(x: Int, z: Int, height: LevelHeightAccessor, random: RandomState): NoiseColumn =
        NoiseColumn(height.minY, Array(height.height) { stateAt(x, height.minY + it, z) })

    override fun getSpawnHeight(height: LevelHeightAccessor): Int = MIN_Y + 1

    override fun getMinY(): Int = MIN_Y

    override fun getGenDepth(): Int = HEIGHT

    override fun getSeaLevel(): Int = MIN_Y - 1

    override fun buildSurface(level: WorldGenRegion, structures: StructureManager, random: RandomState, chunk: ChunkAccess) = Unit

    override fun applyBiomeDecoration(level: WorldGenLevel, chunk: ChunkAccess, structures: StructureManager) = Unit

    override fun spawnOriginalMobs(level: WorldGenRegion) = Unit

    override fun applyCarvers(
        level: WorldGenRegion,
        seed: Long,
        random: RandomState,
        biomes: BiomeManager,
        structures: StructureManager,
        chunk: ChunkAccess,
    ) = Unit

    override fun addDebugScreenInfo(result: MutableList<String>, random: RandomState, pos: BlockPos) = Unit

    companion object {
        const val MIN_Y = 0
        const val HEIGHT = 384
        val SPAWN_POS: BlockPos = BlockPos(0, MIN_Y + 1, 0)
        val CODEC: MapCodec<BossArenaChunkGenerator> =
            Biome.CODEC.fieldOf("biome").xmap(::BossArenaChunkGenerator) { it.biome }

        // Outside the specified 48x48 floor: neither wall steals a playable column.
        private fun isWall(x: Int, z: Int): Boolean = x in -25..24 && z in -25..24 && (x == -25 || x == 24 || z == -25 || z == 24)

        private fun stateAt(x: Int, y: Int, z: Int): BlockState = when {
            y !in MIN_Y until HEIGHT -> Blocks.AIR.defaultBlockState()
            isWall(x, z) -> Blocks.BARRIER.defaultBlockState()
            y == MIN_Y && x in -24..23 && z in -24..23 -> Blocks.BEDROCK.defaultBlockState()
            else -> Blocks.AIR.defaultBlockState()
        }
    }
}
