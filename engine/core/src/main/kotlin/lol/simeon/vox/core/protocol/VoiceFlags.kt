package lol.simeon.vox.core.protocol

/** Bit flags on [VoicePacket.VoiceUp]. */
object VoiceFlags {
    /** Reduced range. */
    const val WHISPER = 0x01
    /** Only the speaker's group hears this frame (no proximity). */
    const val GROUP_ONLY = 0x02
    /** Frame goes to the speaker's active channel instead of proximity. */
    const val CHANNEL = 0x04
}
