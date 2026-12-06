package lol.simeon.vox.codec.opus4j

import lol.simeon.vox.core.audio.OpusDecoder

internal class Opus4jDecoder(private val decoder: de.maxhenkel.opus4j.OpusDecoder) : OpusDecoder {
    // decode(input, fec) maps 1:1 onto opus_decode(..., decode_fec) which is exactly the contract of
    // OpusDecoder.decode: with fec = true only the *previous* (lost) frame is produced and the packet itself
    // is not consumed. The non-deprecated decode(input, frames) would decode the packet as well.
    @Suppress("DEPRECATION")
    override fun decode(packet: ByteArray?, pcm: ShortArray, fec: Boolean): Int {
        val decoded = decoder.decode(packet, fec && packet != null)
        val n = minOf(decoded.size, pcm.size)
        System.arraycopy(decoded, 0, pcm, 0, n)
        return n
    }

    override fun close() = decoder.close()
}
