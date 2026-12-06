package lol.simeon.vox.core.audio

/** Encoder settings. Everything is 48 kHz mono, 20 ms frames (see [lol.simeon.vox.core.protocol.Protocol]). */
data class OpusEncoderConfig(
    val bitrate: Int = 32_000,
    val complexity: Int = 8,
    /** Forward error correction: lets the decoder recover a lost frame from the next one. */
    val fec: Boolean = true,
    /** Expected packet loss percentage hint for FEC. */
    val expectedLossPercent: Int = 10,
    val application: Application = Application.VOIP,
) {
    enum class Application { VOIP, AUDIO, LOW_DELAY }
}
