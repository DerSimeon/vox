package lol.simeon.vox.core.audio

import lol.simeon.vox.core.testing.Signals
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ResamplerTest {
    @Test
    fun `identity passes through`() {
        val r = Resampler(48000, 48000)
        val input = Signals.sine()
        assertEquals(input.toList(), r.process(input).toList())
    }

    @Test
    fun `44100 to 48000 produces the right amount of samples over time`() {
        val r = Resampler(44100, 48000)
        var total = 0
        val chunk = 441 // 10 ms at 44.1k
        repeat(100) { i ->
            total += r.process(Signals.sine(samples = chunk, sampleRate = 44100, phaseOffsetSamples = i * chunk)).size
        }
        // 1 second of input -> 48000 samples +- 2
        assertTrue(abs(total - 48000) <= 2, "got $total")
    }

    @Test
    fun `output is continuous across chunk boundaries`() {
        val r = Resampler(44100, 48000)
        val out = ArrayList<Short>()
        val chunk = 441
        repeat(20) { i ->
            out += r.process(Signals.sine(frequency = 200.0, samples = chunk, sampleRate = 44100, phaseOffsetSamples = i * chunk)).toList()
        }
        // A 200 Hz sine at 48k changes by at most ~ 2*pi*200/48000 * amplitude per sample = ~430 for amp 16383
        var maxStep = 0
        for (i in 1 until out.size) maxStep = maxOf(maxStep, abs(out[i] - out[i - 1]))
        assertTrue(maxStep < 700, "max step $maxStep indicates a discontinuity")
    }

    @Test
    fun `downsampling 48000 to 16000`() {
        val r = Resampler(48000, 16000)
        val out = r.process(Signals.sine(samples = 960))
        assertTrue(out.size in 319..321, "got ${out.size}")
    }
}
