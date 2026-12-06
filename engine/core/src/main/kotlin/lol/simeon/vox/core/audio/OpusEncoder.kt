package lol.simeon.vox.core.audio

import lol.simeon.vox.core.protocol.Protocol

interface OpusEncoder : AutoCloseable {
    /**
     * Encodes exactly [Protocol.FRAME_SAMPLES] samples of 16-bit PCM from [pcm] into [out].
     * @return number of bytes written to [out].
     */
    fun encode(pcm: ShortArray, out: ByteArray): Int

    fun encode(pcm: ShortArray): ByteArray {
        val buf = ByteArray(Protocol.MAX_OPUS_FRAME)
        val n = encode(pcm, buf)
        return buf.copyOf(n)
    }

    fun setBitrate(bitrate: Int)
}
