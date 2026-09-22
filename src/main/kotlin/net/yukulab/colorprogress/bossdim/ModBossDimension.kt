package net.yukulab.colorprogress.bossdim

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.Level
import net.minecraft.world.level.chunk.status.ChunkStatus
import net.minecraft.world.phys.Vec3
import net.yukulab.colorprogress.MOD_ID

object ModBossDimension {
    val ID: Identifier = Identifier.fromNamespaceAndPath(MOD_ID, "boss_arena")
    val KEY: ResourceKey<Level> = ResourceKey.create(Registries.DIMENSION, ID)

    // The outer wall columns at -18 and 18 require chunks -2..1 on both axes.
    private const val FORCED_CHUNK_MIN = -2
    private const val FORCED_CHUNK_MAX = 1

    @JvmStatic
    fun isArena(level: Level): Boolean = level.dimension() == KEY

    fun init() {
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR, ID, BossArenaChunkGenerator.CODEC)
        ServerLifecycleEvents.SERVER_STARTED.register { server ->
            server.getLevel(KEY)?.let { arena ->
                forceArenaChunks(arena)
                BossArenaMigration.get(arena).migrate(arena)
            }
        }
        ServerPlayConnectionEvents.JOIN.register { handler, _, _ -> relocateReturningPlayer(handler.player) }
    }

    /** Saved positions on the retired floor must not strand returning players outside the new walls. */
    private fun relocateReturningPlayer(player: ServerPlayer) {
        if (!isArena(player.level())) return
        val box = player.boundingBox
        val inside = box.minX >= BossArenaGeometry.PLAYABLE_MIN && box.maxX <= BossArenaGeometry.PLAYABLE_MAX + 1 &&
            box.minZ >= BossArenaGeometry.PLAYABLE_MIN && box.maxZ <= BossArenaGeometry.PLAYABLE_MAX + 1 &&
            box.minY >= BossArenaGeometry.MIN_ENTITY_Y
        // Players have no summon ceiling: legitimate high flying positions must stay unchanged.
        if (inside) return
        player.teleportTo(
            player.level(),
            BossArenaGeometry.clampSpawnCoordinate(player.x),
            maxOf(player.y, BossArenaGeometry.MIN_ENTITY_Y + player.y - box.minY + 0.01),
            BossArenaGeometry.clampSpawnCoordinate(player.z),
            emptySet(),
            player.yRot,
            player.xRot,
            false,
        )
        player.deltaMovement = Vec3.ZERO
        player.resetFallDistance()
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
