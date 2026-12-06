package lol.simeon.vox.codec.opus4j

import lol.simeon.vox.core.audio.OpusEncoder

internal class Opus4jEncoder(private val encoder: de.maxhenkel.opus4j.OpusEncoder) : OpusEncoder {
    override fun encode(pcm: ShortArray, out: ByteArray): Int {
        val encoded = encoder.encode(pcm)
        System.arraycopy(encoded, 0, out, 0, encoded.size)
        return encoded.size
    }

    override fun encode(pcm: ShortArray): ByteArray = encoder.encode(pcm)

    /** opus4j 2.x exposes no bitrate control; libopus picks based on the application mode. */
    override fun setBitrate(bitrate: Int) = Unit

    override fun close() = encoder.close()
}
