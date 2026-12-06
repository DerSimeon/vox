package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose

/** Supplies an occlusion gain (0..1) for a speaker/listener pair. Implemented by the occlusion package. */
fun interface OcclusionProvider {
    fun gain(speaker: ParticipantId, from: Pose, listener: ParticipantId, to: Pose): Float

    companion object {
        val NONE = OcclusionProvider { _, _, _, _ -> 1f }
    }
}
