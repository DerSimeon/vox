package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose
import kotlin.math.floor

/**
 * Uniform grid over participant positions, one grid per world. Built once per tick from a
 * [WorldSnapshot]; queries return every participant in the 27 cells around a point.
 * Cell size should be >= the maximum hearing distance so a radius query touches at most 3x3x3 cells.
 */
class SpatialHash(poses: Map<ParticipantId, Pose>, private val cellSize: Double) {
    init { require(cellSize > 0) }

    private val cells = HashMap<Long, MutableList<ParticipantId>>()
    private val worlds = HashMap<String, Int>()

    init {
        for ((id, pose) in poses) {
            cells.getOrPut(key(worldIndex(pose.world), cell(pose.x), cell(pose.y), cell(pose.z))) { ArrayList(4) }.add(id)
        }
    }

    /** Candidates within [radius] of [center] in the same world. Caller must still check exact distance. */
    fun query(center: Pose, radius: Double, out: MutableList<ParticipantId> = ArrayList()): MutableList<ParticipantId> {
        val w = worlds[center.world] ?: return out
        val reach = if (radius <= cellSize) 1 else Math.ceil(radius / cellSize).toInt()
        val cx = cell(center.x); val cy = cell(center.y); val cz = cell(center.z)
        for (dx in -reach..reach) for (dy in -reach..reach) for (dz in -reach..reach) {
            cells[key(w, cx + dx, cy + dy, cz + dz)]?.let { out.addAll(it) }
        }
        return out
    }

    private fun worldIndex(world: String): Int = worlds.getOrPut(world) { worlds.size }

    private fun cell(v: Double): Int = floor(v / cellSize).toInt()

    /** Packs world(8 bits) + three 18-bit signed cell coordinates into a long. */
    private fun key(world: Int, x: Int, y: Int, z: Int): Long {
        val m = 0x3FFFFL
        return (world.toLong() and 0xFF shl 54) or ((x.toLong() and m) shl 36) or ((y.toLong() and m) shl 18) or (z.toLong() and m)
    }
}
