package lol.simeon.vox.codec.opus4j

import lol.simeon.vox.codec.jvm.ConcentusCodecFactory
import lol.simeon.vox.core.audio.OpusCodecs
import lol.simeon.vox.core.audio.OpusEncoderConfig
import lol.simeon.vox.core.protocol.Protocol
import org.junit.jupiter.api.Assumptions.assumeTrue
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Runs only where the opus4j natives load (Windows/macOS/Linux x64 + arm64). */
class Opus4jRoundTripTest {
    private val factory = Opus4jCodecFactory()

    private fun sine(frame: Int) = ShortArray(Protocol.FRAME_SAMPLES) { i ->
        val t = (frame * Protocol.FRAME_SAMPLES + i).toDouble() / Protocol.SAMPLE_RATE
        (sin(2 * PI * 440.0 * t) * 0.5 * Short.MAX_VALUE).toInt().toShort()
    }

    private fun rms(pcm: ShortArray): Double = sqrt(pcm.sumOf { it.toDouble() * it } / pcm.size)

    @Test
    fun `native codec is preferred over the jvm one when available`() {
        assumeTrue(factory.available, "opus4j natives not available on this platform")
        assertEquals("opus4j", OpusCodecs.best().name)
    }

    @Test
    fun `native encode decode round trip and plc`() {
        assumeTrue(factory.available)
        val enc = factory.createEncoder(OpusEncoderConfig())
        val dec = factory.createDecoder()
        val pcm = ShortArray(Protocol.FRAME_SAMPLES)
        for (f in 0 until 10) {
            val packet = enc.encode(sine(f))
            assertTrue(packet.size in 10..400, "packet size ${packet.size}")
            assertEquals(Protocol.FRAME_SAMPLES, dec.decode(packet, pcm))
        }
        assertTrue(rms(pcm) / rms(sine(9)) in 0.7..1.3)
        assertEquals(Protocol.FRAME_SAMPLES, dec.decode(null, pcm))
        assertEquals(Protocol.FRAME_SAMPLES, dec.decode(enc.encode(sine(11)), pcm, fec = true))
        enc.close()
        dec.close()
    }

    @Test
    fun `native and jvm codecs interoperate`() {
        assumeTrue(factory.available)
        val jvm = ConcentusCodecFactory()
        val nativeEnc = factory.createEncoder()
        val jvmDec = jvm.createDecoder()
        val jvmEnc = jvm.createEncoder()
        val nativeDec = factory.createDecoder()
        val pcm = ShortArray(Protocol.FRAME_SAMPLES)
        for (f in 0 until 10) {
            assertEquals(Protocol.FRAME_SAMPLES, jvmDec.decode(nativeEnc.encode(sine(f)), pcm))
            assertEquals(Protocol.FRAME_SAMPLES, nativeDec.decode(jvmEnc.encode(sine(f)), pcm))
        }
        assertTrue(rms(pcm) > 1000)
    }
}
