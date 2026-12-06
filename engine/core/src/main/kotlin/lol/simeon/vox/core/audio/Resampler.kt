package lol.simeon.vox.core.audio

/**
 * Streaming linear-interpolation resampler for 16-bit mono PCM. Good enough for microphone rates
 * (44.1k/48k/16k) into the 48 kHz engine rate; keeps fractional position and one sample of history across
 * calls so consecutive frames stay continuous.
 */
class Resampler(val inputRate: Int, val outputRate: Int) {
    init { require(inputRate > 0 && outputRate > 0) }

    private val step = inputRate.toDouble() / outputRate

    /** Position in the virtual stream where index 0 = [history] and index k = input[k-1]. */
    private var position = 1.0
    private var history = 0

    val isIdentity: Boolean get() = inputRate == outputRate

    /** Resamples [count] samples of [input]. Returns a freshly sized output array. */
    fun process(input: ShortArray, count: Int = input.size): ShortArray {
        if (isIdentity) return input.copyOf(count)
        if (count == 0) return ShortArray(0)
        val out = ShortArray((count / step).toInt() + 2)
        var n = 0
        while (position < count) {
            val i0 = position.toInt()
            val frac = position - i0
            val s0 = if (i0 == 0) history else input[i0 - 1].toInt()
            val s1 = input[i0].toInt()
            out[n++] = (s0 + (s1 - s0) * frac + 0.5).toInt().coerceIn(-32768, 32767).toShort()
            position += step
        }
        position -= count
        history = input[count - 1].toInt()
        return if (n == out.size) out else out.copyOf(n)
    }

    fun reset() { position = 1.0; history = 0 }
}
