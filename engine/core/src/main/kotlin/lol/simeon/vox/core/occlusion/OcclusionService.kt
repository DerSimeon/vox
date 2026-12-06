package lol.simeon.vox.core.occlusion

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose
import lol.simeon.vox.core.routing.OcclusionProvider
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.exp

/**
 * Computes occlusion gain between two poses by tracing through the [BlockSampler], with a short-lived
 * per-pair cache so a talking player does not re-trace 50 rays per 20 ms frame.
 */
class OcclusionService(
    @Volatile var config: OcclusionConfig,
    @Volatile var sampler: BlockSampler,
    private val clock: () -> Long = System::currentTimeMillis,
) : OcclusionProvider {

    private class Cached(val gain: Float, val at: Long)

    private val cache = ConcurrentHashMap<Long, Cached>()

    override fun gain(speaker: ParticipantId, from: Pose, listener: ParticipantId, to: Pose): Float {
        val cfg = config
        if (!cfg.enabled) return 1f
        if (from.world != to.world) return 0f
        val now = clock()
        val key = pairKey(speaker, listener)
        cache[key]?.let { if (now - it.at < cfg.cacheTtlMs) return it.gain }
        val gain = trace(from, to, cfg)
        cache[key] = Cached(gain, now)
        return gain
    }

    /** Uncached trace. */
    fun trace(from: Pose, to: Pose, cfg: OcclusionConfig = config): Float {
        if (from.distanceTo(to) > cfg.maxRayLength) return 1f
        var sum = 0.0
        val s = sampler
        DdaRaycast.trace(from.x, from.y, from.z, to.x, to.y, to.z) { x, y, z, len ->
            val d = s.dampening(from.world, x, y, z)
            if (d > 0f) sum += d * len
            true
        }
        if (sum == 0.0) return 1f
        return exp(-cfg.strength * sum).toFloat().coerceAtLeast(cfg.minGain)
    }

    fun forget(participant: ParticipantId) {
        cache.keys.removeIf { (it ushr 32).toInt() == participant.value || it.toInt() == participant.value }
    }

    /** Drop entries older than the TTL. Call occasionally from the voice thread. */
    fun prune() {
        val cutoff = clock() - config.cacheTtlMs * 4
        cache.values.removeIf { it.at < cutoff }
    }

    private fun pairKey(a: ParticipantId, b: ParticipantId): Long {
        val lo = minOf(a.value, b.value)
        val hi = maxOf(a.value, b.value)
        return (lo.toLong() shl 32) or (hi.toLong() and 0xFFFF_FFFFL)
    }
}
