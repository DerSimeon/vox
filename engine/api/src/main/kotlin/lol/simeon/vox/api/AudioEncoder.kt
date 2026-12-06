package lol.simeon.vox.api

/** Samples in one 20 ms frame of 48 kHz mono audio, the only frame size Vox sends. */
const val FRAME_SAMPLES = 960

/** Opus encoder for 20 ms frames of 48 kHz mono 16-bit PCM ([FRAME_SAMPLES] samples). Not thread-safe. */
interface AudioEncoder : AutoCloseable {
    fun encode(pcm: ShortArray): ByteArray
}
