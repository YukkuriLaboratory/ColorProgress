package net.yukulab.colorprogress.bossdim

import com.mojang.serialization.Codec
import net.minecraft.core.BlockPos
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.datafix.DataFixTypes
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.saveddata.SavedData
import net.minecraft.world.level.saveddata.SavedDataType

/** Retire only blocks belonging to the old generated arena, without clearing player additions. */
class BossArenaMigration(private var version: Int = 0) : SavedData() {
    fun migrate(arena: ServerLevel): Int {
        if (version >= CURRENT_VERSION) return 0
        var changed = 0
        val position = BlockPos.MutableBlockPos()
        fun update(x: Int, y: Int, z: Int) {
            position.set(x, y, z)
            val current = arena.getBlockState(position)
            val oldFloor = y == BossArenaGeometry.FLOOR_Y && x in -24..23 && z in -24..23
            val oldWall = x in -25..24 && z in -25..24 && (x == -25 || x == 24 || z == -25 || z == 24)
            val generated = (oldFloor && current.`is`(Blocks.BEDROCK)) || (oldWall && current.`is`(Blocks.BARRIER))
            if (!current.isAir && !generated) return
            val replacement = when {
                BossArenaGeometry.isWall(x, z) -> Blocks.BARRIER
                y == BossArenaGeometry.FLOOR_Y && BossArenaGeometry.isFloor(x, z) -> Blocks.BEDROCK
                else -> Blocks.AIR
            }.defaultBlockState()
            if (current != replacement && arena.setBlock(position, replacement, 3)) changed++
        }
        for (x in -25..24) {
            for (z in -25..24) {
                val oldWall = x == -25 || x == 24 || z == -25 || z == 24
                val top = if (oldWall || BossArenaGeometry.isWall(x, z)) BossArenaChunkGenerator.HEIGHT - 1 else BossArenaGeometry.FLOOR_Y
                for (y in BossArenaGeometry.FLOOR_Y..top) update(x, y, z)
            }
        }
        version = CURRENT_VERSION
        setDirty()
        return changed
    }

    companion object {
        private const val CURRENT_VERSION = 1
        val CODEC: Codec<BossArenaMigration> = Codec.INT.optionalFieldOf("geometry_version", 0)
            .xmap(::BossArenaMigration) { it.version }.codec()
        val TYPE: SavedDataType<BossArenaMigration> = SavedDataType(
            Identifier.fromNamespaceAndPath("colorprogress", "boss_arena_geometry"),
            { BossArenaMigration() },
            CODEC,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE,
        )

        fun get(arena: ServerLevel): BossArenaMigration = arena.dataStorage.computeIfAbsent(TYPE)
    }
}
