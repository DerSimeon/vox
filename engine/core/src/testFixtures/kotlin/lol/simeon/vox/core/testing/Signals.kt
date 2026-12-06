package lol.simeon.vox.core.testing

import lol.simeon.vox.core.protocol.Protocol
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** Synthetic PCM signals for tests. */
object Signals {
    fun sine(
        frequency: Double = 440.0,
        amplitude: Double = 0.5,
        samples: Int = Protocol.FRAME_SAMPLES,
        sampleRate: Int = Protocol.SAMPLE_RATE,
        phaseOffsetSamples: Int = 0,
    ): ShortArray = ShortArray(samples) { i ->
        (sin(2 * PI * frequency * (i + phaseOffsetSamples) / sampleRate) * amplitude * Short.MAX_VALUE).toInt().toShort()
    }

    /** Signal-to-noise ratio in dB of [actual] against [reference], with optional sample delay of [actual]. */
    fun snrDb(reference: ShortArray, actual: ShortArray, delay: Int = 0): Double {
        var signal = 0.0
        var noise = 0.0
        val n = minOf(reference.size, actual.size - delay)
        for (i in 0 until n) {
            val r = reference[i].toDouble()
            val a = actual[i + delay].toDouble()
            signal += r * r
            noise += (r - a) * (r - a)
        }
        if (noise == 0.0) return 200.0
        return 10 * log10(signal / noise)
    }

    fun rms(pcm: ShortArray): Double {
        var s = 0.0
        for (v in pcm) s += v.toDouble() * v
        return sqrt(s / pcm.size)
    }
}
