package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose

/**
 * Immutable view of every participant's position for one tick. Built by the platform on the game thread,
 * handed to the voice thread, never mutated. [spatial] is built lazily on first use.
 */
class WorldSnapshot(
    val poses: Map<ParticipantId, Pose>,
    val tick: Long,
    private val cellSize: Double,
) {
    val spatial: SpatialHash by lazy { SpatialHash(poses, cellSize) }

    operator fun get(id: ParticipantId): Pose? = poses[id]

    companion object {
        fun empty(cellSize: Double = 64.0) = WorldSnapshot(emptyMap(), 0, cellSize)
    }
}
