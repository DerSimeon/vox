package lol.simeon.vox.codec.jvm

import lol.simeon.vox.core.audio.OpusDecoder
import lol.simeon.vox.core.protocol.Protocol

internal class ConcentusDecoder : OpusDecoder {
    private val decoder = io.github.jaredmdobson.concentus.OpusDecoder(Protocol.SAMPLE_RATE, Protocol.CHANNELS)

    override fun decode(packet: ByteArray?, pcm: ShortArray, fec: Boolean): Int =
        if (packet == null) {
            decoder.decode(null, 0, 0, pcm, 0, Protocol.FRAME_SAMPLES, false)
        } else {
            decoder.decode(packet, 0, packet.size, pcm, 0, Protocol.FRAME_SAMPLES, fec)
        }

    override fun close() = Unit
}
