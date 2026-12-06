package lol.simeon.vox.client

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.core.protocol.NoticeLevel

/** Things the platform UI wants to react to. Delivered on the client audio thread. */
sealed interface ClientEvent {
    data class StateChanged(val state: ConnectionState) : ClientEvent
    data class Notice(val level: NoticeLevel, val text: String) : ClientEvent
    data class Disconnected(val reason: String) : ClientEvent
    data class SpeakerStarted(val speaker: ParticipantId) : ClientEvent
    data class SpeakerStopped(val speaker: ParticipantId) : ClientEvent
    data class Transmitting(val active: Boolean) : ClientEvent
    /** Roster/group/self-state changed; UI should re-read [VoiceClient.roster]. */
    data object RosterChanged : ClientEvent
}
