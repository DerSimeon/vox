package lol.simeon.vox.core.routing

import lol.simeon.vox.core.audio.GainCurve

data class RoutingConfig(
    val maxDistance: Double = 48.0,
    val whisperDistance: Double = 12.0,
    val gainCurve: GainCurve = GainCurve.inverse(),
    val groupsEnabled: Boolean = true,
    /** Members of a non-isolated group also hear nearby non-members. */
    val groupProximity: Boolean = true,
    /** Gain below which a delivery is dropped entirely. */
    val minAudibleGain: Float = 0.005f,
)
