package lol.simeon.vox.api

import java.util.UUID

/**
 * Entry point for addons. Obtained from the platform (e.g. `VoxApi.get()` in mods, services manager on Paper).
 * All methods are thread-safe; mutations are applied on the voice thread.
 */
interface VoxApi {
    val version: String

    fun participant(player: UUID): ParticipantId?
    fun identity(id: ParticipantId): Identity?
    fun participants(): Collection<ParticipantId>

    fun isTalking(id: ParticipantId): Boolean
    fun isMuted(id: ParticipantId): Boolean
    fun setMuted(id: ParticipantId, muted: Boolean, by: ParticipantId? = null)

    /** Server-side deafen: the participant receives no audio at all. Silent - no notice, no roster change. */
    fun setDeafened(id: ParticipantId, deafened: Boolean)

    /** Server-side per-pair volume multiplier (listener hears speaker at this gain). */
    fun setVolume(listener: ParticipantId, speaker: ParticipantId, gain: Float)

    fun groupOf(id: ParticipantId): GroupId?
    fun createGroup(owner: ParticipantId, name: String, password: String? = null, isolated: Boolean = false): GroupId
    fun joinGroup(id: ParticipantId, group: GroupId, password: String? = null): Boolean
    fun leaveGroup(id: ParticipantId)

    fun channels(): Collection<ChannelId>
    fun joinChannel(id: ParticipantId, channel: ChannelId): Boolean
    fun leaveChannel(id: ParticipantId, channel: ChannelId)

    /** Per-participant occlusion override (null = use config). 0 = never occluded, 1 = normal. */
    fun setOcclusionScale(id: ParticipantId, scale: Float?)

    fun registerAudioSource(source: AudioSource): ParticipantId
    fun unregisterAudioSource(id: ParticipantId)

    // ---- microphone pipeline ----

    /** Handlers run for every microphone frame, highest [priority] first; equal priorities in registration order. */
    fun addMicrophoneHandler(handler: MicrophoneHandler, priority: Int = 0)
    fun removeMicrophoneHandler(handler: MicrophoneHandler)

    // ---- addon streams (radio, phone, ...) ----

    /**
     * A category with its own client volume slider, e.g. `registerCategory("radio", "Radio")`.
     * Idempotent per [name], so plugin reloads get the same category back.
     */
    fun registerCategory(name: String, displayName: String): VoiceCategory

    /**
     * A voice stream addons push frames into. Clients treat it as its own speaker (own jitter buffer and decoder),
     * so a radio copy never collides with the speaker's proximity voice. Close with [closeStream].
     */
    fun createStream(name: String, category: VoiceCategory): ParticipantId
    fun closeStream(stream: ParticipantId)

    /** Plays one Opus frame from [stream] to exactly [listeners], non-positional ("in the ear"). */
    fun sendFrame(stream: ParticipantId, opus: ByteArray, listeners: Collection<ParticipantId>)

    /** Plays one Opus frame from [stream] at [pose], heard like a speaker standing there (falloff, occlusion). */
    fun sendFrame(stream: ParticipantId, opus: ByteArray, pose: Pose, maxDistance: Double? = null)

    /** Opus codecs matching the wire format, for addons that process audio (filters, mixing). */
    fun createEncoder(): AudioEncoder
    fun createDecoder(): AudioDecoder

    fun addListener(listener: VoxEventListener)
    fun removeListener(listener: VoxEventListener)
}
