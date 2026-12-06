package lol.simeon.vox.core.occlusion

data class OcclusionConfig(
    val enabled: Boolean = true,
    /** Exponential falloff strength: gain = exp(-strength * sum(dampening * pathLength)). */
    val strength: Float = 1.2f,
    /** Never attenuate below this (0 = walls can fully silence). */
    val minGain: Float = 0.0f,
    /** How long a computed pair gain is reused before re-tracing. */
    val cacheTtlMs: Long = 150,
    /** Rays longer than this are not traced (gain assumed 1). */
    val maxRayLength: Double = 128.0,
)
