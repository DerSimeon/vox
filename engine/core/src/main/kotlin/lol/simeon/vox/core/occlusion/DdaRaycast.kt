package lol.simeon.vox.core.occlusion

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Amanatides and Woo voxel traversal. Visits every unit cube the segment passes through, in order,
 * with the length of the segment inside that cube.
 */
object DdaRaycast {
    fun interface Visitor {
        /** @return false to stop the traversal early. */
        fun visit(x: Int, y: Int, z: Int, length: Double): Boolean
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    fun trace(x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double, visitor: Visitor) {
        val dx = x1 - x0
        val dy = y1 - y0
        val dz = z1 - z0
        val total = sqrt(dx * dx + dy * dy + dz * dz)
        if (total < 1e-9) {
            visitor.visit(floor(x0).toInt(), floor(y0).toInt(), floor(z0).toInt(), 0.0)
            return
        }
        var x = floor(x0).toInt()
        var y = floor(y0).toInt()
        var z = floor(z0).toInt()
        val endX = floor(x1).toInt()
        val endY = floor(y1).toInt()
        val endZ = floor(z1).toInt()

        val stepX = if (dx > 0) 1 else if (dx < 0) -1 else 0
        val stepY = if (dy > 0) 1 else if (dy < 0) -1 else 0
        val stepZ = if (dz > 0) 1 else if (dz < 0) -1 else 0

        // t is the parameter along the ray, 0..1.
        val tDeltaX = if (stepX != 0) abs(1.0 / dx) else Double.POSITIVE_INFINITY
        val tDeltaY = if (stepY != 0) abs(1.0 / dy) else Double.POSITIVE_INFINITY
        val tDeltaZ = if (stepZ != 0) abs(1.0 / dz) else Double.POSITIVE_INFINITY

        var tMaxX = if (stepX > 0) (x + 1 - x0) / dx else if (stepX < 0) (x - x0) / dx else Double.POSITIVE_INFINITY
        var tMaxY = if (stepY > 0) (y + 1 - y0) / dy else if (stepY < 0) (y - y0) / dy else Double.POSITIVE_INFINITY
        var tMaxZ = if (stepZ > 0) (z + 1 - z0) / dz else if (stepZ < 0) (z - z0) / dz else Double.POSITIVE_INFINITY

        var t = 0.0
        var guard = 0
        val maxSteps = (abs(endX - x) + abs(endY - y) + abs(endZ - z)) + 3
        while (guard++ <= maxSteps) {
            val tNext = minOf(tMaxX, tMaxY, tMaxZ).coerceAtMost(1.0)
            if (!visitor.visit(x, y, z, (tNext - t) * total)) return
            if (x == endX && y == endY && z == endZ) return
            if (tNext >= 1.0) return
            t = tNext
            when {
                tMaxX <= tMaxY && tMaxX <= tMaxZ -> {
                    x += stepX
                    tMaxX += tDeltaX
                }
                tMaxY <= tMaxZ -> {
                    y += stepY
                    tMaxY += tDeltaY
                }
                else -> {
                    z += stepZ
                    tMaxZ += tDeltaZ
                }
            }
        }
    }
}
