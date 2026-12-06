package lol.simeon.vox.api

/** Opus decoder; keep one per stream, decoders carry state between frames. Not thread-safe. */
interface AudioDecoder : AutoCloseable {
    /** Decodes one frame to [FRAME_SAMPLES] samples; null runs packet-loss concealment. */
    fun decode(opus: ByteArray?): ShortArray
}
