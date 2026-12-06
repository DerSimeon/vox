package lol.simeon.vox.server.sim

import lol.simeon.vox.client.AudioCapture
import lol.simeon.vox.core.protocol.Protocol
import kotlin.math.PI
import kotlin.math.sin

/** Microphone that yields one frame of sine (or silence) per [read] while [speaking]. */
class FakeCapture(override val sampleRate: Int = Protocol.SAMPLE_RATE, private val frequency: Double = 440.0) : AudioCapture {
    var speaking: Boolean = false
    var amplitude: Double = 0.5
    private var phase = 0L
    private var frameSamples = sampleRate / 1000 * Protocol.FRAME_MS
    var framesRead = 0; private set

    override fun start() = Unit
    override fun stop() = Unit
    override fun close() = Unit

    override fun read(buffer: ShortArray): Int {
        val n = minOf(frameSamples, buffer.size)
        for (i in 0 until n) {
            val v = if (speaking) sin(2 * PI * frequency * (phase + i) / sampleRate) * amplitude * Short.MAX_VALUE else 0.0
            buffer[i] = v.toInt().toShort()
        }
        phase += n
        framesRead++
        return n
    }
}
