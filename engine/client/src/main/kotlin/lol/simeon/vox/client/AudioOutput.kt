package lol.simeon.vox.client

import lol.simeon.vox.api.ParticipantId

/** Playback sink implemented by the platform (OpenAL sources per speaker, WebAudio, a test recorder). */
interface AudioOutput : AutoCloseable {
    /** Queue one 20 ms 48 kHz mono frame for [speaker]. Called on the client audio thread. */
    fun play(speaker: ParticipantId, pcm: ShortArray, params: SpatialParams)

    /** Speaker went silent; release/stop its source. */
    fun stop(speaker: ParticipantId)

    /** Called once per 20 ms tick on the client audio thread before any [play] calls (listener updates etc.). */
    fun tick() = Unit
}
