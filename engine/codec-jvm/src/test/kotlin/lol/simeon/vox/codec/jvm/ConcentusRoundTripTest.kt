package lol.simeon.vox.codec.jvm

import lol.simeon.vox.core.audio.OpusCodecs
import lol.simeon.vox.core.audio.OpusEncoderConfig
import lol.simeon.vox.core.protocol.Protocol
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConcentusRoundTripTest {
    private val factory = ConcentusCodecFactory()

    private fun sine(frame: Int, freq: Double = 440.0, amp: Double = 0.5) = ShortArray(Protocol.FRAME_SAMPLES) { i ->
        (sin(2 * PI * freq * (frame * Protocol.FRAME_SAMPLES + i) / Protocol.SAMPLE_RATE) * amp * Short.MAX_VALUE).toInt().toShort()
    }

    private fun rms(pcm: ShortArray): Double = sqrt(pcm.sumOf { it.toDouble() * it } / pcm.size)

    @Test
    fun `factory is discoverable via ServiceLoader`() {
        assertTrue(OpusCodecs.available().any { it.name == "concentus" })
    }

    @Test
    fun `sine survives encode decode with acceptable quality`() {
        val enc = factory.createEncoder(OpusEncoderConfig(bitrate = 48_000))
        val dec = factory.createDecoder()
        val pcm = ShortArray(Protocol.FRAME_SAMPLES)
        var maxSize = 0
        // let the codec settle over a few frames, then measure
        var lastIn = ShortArray(0)
        for (f in 0 until 25) {
            val input = sine(f)
            val packet = enc.encode(input)
            maxSize = maxOf(maxSize, packet.size)
            assertEquals(Protocol.FRAME_SAMPLES, dec.decode(packet, pcm))
            lastIn = input
        }
        assertTrue(maxSize in 20..300, "packet size $maxSize")
        // Opus adds delay; compare energy rather than sample alignment
        val ratio = rms(pcm) / rms(lastIn)
        assertTrue(ratio in 0.7..1.3, "energy ratio $ratio")
        // spectral sanity: decoded should be dominated by 440 Hz -> correlation with a delayed sine is high
        val best = (0 until 400).maxOf { delay -> correlation(pcm, sine(24, phaseDelay = delay)) }
        assertTrue(best > 0.9, "best correlation $best")
    }

    @Test
    fun `packet loss concealment and fec produce full frames`() {
        val enc = factory.createEncoder(OpusEncoderConfig(fec = true, expectedLossPercent = 20))
        val dec = factory.createDecoder()
        val pcm = ShortArray(Protocol.FRAME_SAMPLES)
        val packets = (0 until 10).map { enc.encode(sine(it)) }
        for (i in 0 until 5) dec.decode(packets[i], pcm)
        // frame 5 lost: PLC
        assertEquals(Protocol.FRAME_SAMPLES, dec.decode(null, pcm))
        assertTrue(rms(pcm) > 100, "PLC output is not silence")
        // frame 6 lost, recover from frame 7 via FEC, then decode 7 normally
        assertEquals(Protocol.FRAME_SAMPLES, dec.decode(packets[7], pcm, fec = true))
        assertEquals(Protocol.FRAME_SAMPLES, dec.decode(packets[7], pcm))
    }

    private fun sine(frame: Int, phaseDelay: Int) = ShortArray(Protocol.FRAME_SAMPLES) { i ->
        val t = (frame * Protocol.FRAME_SAMPLES + i - phaseDelay).toDouble() / Protocol.SAMPLE_RATE
        (sin(2 * PI * 440.0 * t) * 0.5 * Short.MAX_VALUE).toInt().toShort()
    }

    private fun correlation(a: ShortArray, b: ShortArray): Double {
        var ab = 0.0; var aa = 0.0; var bb = 0.0
        for (i in a.indices) { ab += a[i].toDouble() * b[i]; aa += a[i].toDouble() * a[i]; bb += b[i].toDouble() * b[i] }
        return ab / sqrt(aa * bb)
    }

    @Suppress("unused")
    private fun db(x: Double) = 20 * log10(x)
}
