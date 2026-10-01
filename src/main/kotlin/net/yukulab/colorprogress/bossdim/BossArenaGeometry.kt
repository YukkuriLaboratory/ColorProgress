package net.yukulab.colorprogress.bossdim

import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** Block coordinates and entity bounds share the same 35 x 35 playable floor. */
object BossArenaGeometry {
    const val PLAYABLE_MIN = -17
    const val PLAYABLE_MAX = 17

    // The floor blocks -17..17 occupy [-17, 18] in entity coordinates.
    val CENTER_XZ = (PLAYABLE_MIN + PLAYABLE_MAX + 1) / 2.0
    const val WALL_MIN = PLAYABLE_MIN - 1
    const val WALL_MAX = PLAYABLE_MAX + 1
    const val FLOOR_Y = 0
    const val MIN_ENTITY_Y = FLOOR_Y + 1.0
    const val MAX_ENTITY_Y = 25.0
    const val SPAWN_MIN = -14.0
    const val SPAWN_MAX = 15.0
    private const val BOUNDARY_PADDING = 0.01

    fun isFloor(x: Int, z: Int): Boolean = x in PLAYABLE_MIN..PLAYABLE_MAX && z in PLAYABLE_MIN..PLAYABLE_MAX

    fun isWall(x: Int, z: Int): Boolean =
        x in WALL_MIN..WALL_MAX && z in WALL_MIN..WALL_MAX && (x == WALL_MIN || x == WALL_MAX || z == WALL_MIN || z == WALL_MAX)

    fun clampSpawnCoordinate(value: Double): Double = value.coerceIn(SPAWN_MIN, SPAWN_MAX)

    fun contains(box: AABB): Boolean = box.minX >= PLAYABLE_MIN && box.maxX <= PLAYABLE_MAX + 1 &&
        box.minZ >= PLAYABLE_MIN && box.maxZ <= PLAYABLE_MAX + 1 &&
        box.minY >= MIN_ENTITY_Y && box.maxY <= MAX_ENTITY_Y

    /** Account for the actual box, including large summons and any noncentral entity origin. */
    fun clampPosition(position: Vec3, box: AABB): Vec3 = Vec3(
        position.x.coerceIn(
            PLAYABLE_MIN + position.x - box.minX + BOUNDARY_PADDING,
            PLAYABLE_MAX + 1 - (box.maxX - position.x) - BOUNDARY_PADDING,
        ),
        position.y.coerceIn(
            MIN_ENTITY_Y + position.y - box.minY + BOUNDARY_PADDING,
            MAX_ENTITY_Y - (box.maxY - position.y) - BOUNDARY_PADDING,
        ),
        position.z.coerceIn(
            PLAYABLE_MIN + position.z - box.minZ + BOUNDARY_PADDING,
            PLAYABLE_MAX + 1 - (box.maxZ - position.z) - BOUNDARY_PADDING,
        ),
    )
}
