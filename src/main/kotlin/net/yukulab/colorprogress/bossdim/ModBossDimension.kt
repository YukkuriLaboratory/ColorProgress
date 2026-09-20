package net.yukulab.colorprogress.bossdim

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.Level
import net.minecraft.world.level.chunk.status.ChunkStatus
import net.yukulab.colorprogress.MOD_ID

object ModBossDimension {
    val ID: Identifier = Identifier.fromNamespaceAndPath(MOD_ID, "boss_arena")
    val KEY: ResourceKey<Level> = ResourceKey.create(Registries.DIMENSION, ID)

    // Arena clamps boss/summon positions to x/z in [-22, 21], i.e. chunks -2..1 on both axes.
    private const val FORCED_CHUNK_MIN = -2
    private const val FORCED_CHUNK_MAX = 1

    @JvmStatic
    fun isArena(level: Level): Boolean = level.dimension() == KEY

    fun init() {
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR, ID, BossArenaChunkGenerator.CODEC)
        ServerLifecycleEvents.SERVER_STARTED.register { server ->
            server.getLevel(KEY)?.let(::forceArenaChunks)
        }
    }

    /** Without tickets, freshly spawned entities stay invisible to allEntities/getEntity. */
    private fun forceArenaChunks(arena: ServerLevel) {
        for (chunkX in FORCED_CHUNK_MIN..FORCED_CHUNK_MAX) {
            for (chunkZ in FORCED_CHUNK_MIN..FORCED_CHUNK_MAX) {
                arena.getChunk(chunkX, chunkZ, ChunkStatus.FULL, true)
                arena.setChunkForced(chunkX, chunkZ, true)
            }
        }
        // Apply the forced tickets synchronously; waiting for the next chunk-source tick races the caller.
        val chunkMap = arena.chunkSource.chunkMap
        chunkMap.distanceManager.runAllUpdates(chunkMap)
    }
}
