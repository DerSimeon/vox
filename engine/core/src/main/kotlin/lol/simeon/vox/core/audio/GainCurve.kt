package lol.simeon.vox.core.audio

import kotlin.math.pow

/** Maps speaker/listener distance to a gain in 0..1. */
fun interface GainCurve {
    fun gain(distance: Double, maxDistance: Double): Float

    companion object {
        /** Full volume until [referenceFraction] of max distance, then linear to 0. */
        fun linear(referenceFraction: Double = 0.1): GainCurve = GainCurve { d, max ->
            if (max <= 0) return@GainCurve 0f
            val ref = max * referenceFraction
            when {
                d <= ref -> 1f
                d >= max -> 0f
                else -> (1.0 - (d - ref) / (max - ref)).toFloat()
            }
        }

        /** Inverse-distance with a smooth fade to zero at max distance (closer to how OpenAL rolls off). */
        fun inverse(referenceFraction: Double = 0.1, rolloff: Double = 1.0): GainCurve = GainCurve { d, max ->
            if (max <= 0 || d >= max) return@GainCurve 0f
            val ref = (max * referenceFraction).coerceAtLeast(0.01)
            val g = if (d <= ref) 1.0 else ref / (ref + rolloff * (d - ref))
            // fade out over the last 20 % so it does not pop at the edge
            val fadeStart = max * 0.8
            val fade = if (d > fadeStart) 1.0 - (d - fadeStart) / (max - fadeStart) else 1.0
            (g * fade).toFloat()
        }

        /** Exponential: gain = (1 - d/max)^[exponent]. */
        fun exponential(exponent: Double = 2.0): GainCurve = GainCurve { d, max ->
            if (max <= 0 || d >= max) 0f else (1.0 - d / max).pow(exponent).toFloat()
        }

        fun byName(name: String): GainCurve = when (name.lowercase()) {
            "linear" -> linear()
            "inverse" -> inverse()
            "exponential", "exp" -> exponential()
            else -> throw IllegalArgumentException("Unknown gain curve '$name'")
        }
    }
}
