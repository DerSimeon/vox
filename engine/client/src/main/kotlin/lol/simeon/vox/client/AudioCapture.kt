package lol.simeon.vox.client

/** Microphone source implemented by the platform (OpenAL capture, WebAudio, a test signal generator). */
interface AudioCapture : AutoCloseable {
    val sampleRate: Int

    fun start()
    fun stop()

    /**
     * Non-blocking read of up to [buffer].size samples of 16-bit mono PCM.
     * @return samples written, 0 if none are available yet.
     */
    fun read(buffer: ShortArray): Int
}
