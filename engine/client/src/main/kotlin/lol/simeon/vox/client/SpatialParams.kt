package lol.simeon.vox.client

import lol.simeon.vox.api.VoiceCategory

/** Where and how a decoded frame should be rendered. [positional] false = play centred (group/channel/global). */
data class SpatialParams(
    val category: VoiceCategory,
    val positional: Boolean,
    val x: Float,
    val y: Float,
    val z: Float,
    val gain: Float,
)
