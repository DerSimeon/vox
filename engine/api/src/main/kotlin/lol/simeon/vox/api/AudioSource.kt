package lol.simeon.vox.api

/**
 * An addon-provided audio source (e.g. a radio block, a music player). The engine polls [nextFrame]
 * every 20 ms while the source is registered and routes it like a speaking participant located at [pose].
 */
interface AudioSource {
    val name: String
    /** Current position, or null for a non-positional (global/channel) source. */
    val pose: Pose?
    val category: VoiceCategory
    /** Max hearing distance override; null = server default. */
    val maxDistance: Double?
    /**
     * Returns one 20 ms Opus frame, or null if silent right now. Called from the voice thread.
     */
    fun nextFrame(): ByteArray?
}
