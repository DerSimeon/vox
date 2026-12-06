package lol.simeon.vox.api

/**
 * One microphone frame on its way from [speaker] to the router. [MicrophoneHandler]s may cancel it, replace
 * the audio or change how far it carries. Lives only for the duration of the handler chain - do not keep it.
 */
class MicrophoneFrame(
    val speaker: ParticipantId,
    val sequence: Int,
    /** The speaker holds the whisper key (and may whisper). */
    val whisper: Boolean,
    opus: ByteArray,
) {
    /** One 20 ms Opus frame (48 kHz mono). Replace it to change what listeners hear. */
    var opus: ByteArray = opus
        set(value) {
            require(value.size <= MAX_OPUS_BYTES) { "Opus frame too large: ${value.size} bytes" }
            field = value
        }

    /** Cancelled frames reach nobody, and later handlers do not see them. */
    var cancelled: Boolean = false

    /** Proximity range for this frame in blocks; null = server default (whisper range while whispering). */
    var maxDistance: Double? = null

    companion object {
        const val MAX_OPUS_BYTES = 1024
    }
}

