package lol.simeon.vox.api

import kotlin.math.sqrt

/** Position + orientation of a participant's ears/mouth. World coordinates at eye height. */
data class Pose(
    val world: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val yaw: Float = 0f,
    val pitch: Float = 0f,
) {
    fun distanceSquaredTo(o: Pose): Double {
        val dx = x - o.x
        val dy = y - o.y
        val dz = z - o.z
        return dx * dx + dy * dy + dz * dz
    }

    fun distanceTo(o: Pose): Double = sqrt(distanceSquaredTo(o))
}
