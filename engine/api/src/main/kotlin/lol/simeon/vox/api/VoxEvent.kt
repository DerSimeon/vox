package lol.simeon.vox.api

/** Events emitted by the engine. Platforms re-publish these on their own event bus. */
sealed interface VoxEvent {
    data class ParticipantJoined(val id: ParticipantId, val identity: Identity) : VoxEvent
    data class ParticipantLeft(val id: ParticipantId, val identity: Identity) : VoxEvent
    data class TalkStarted(val id: ParticipantId) : VoxEvent
    data class TalkStopped(val id: ParticipantId) : VoxEvent
    data class GroupCreated(val group: GroupId, val owner: ParticipantId, val name: String) : VoxEvent
    data class GroupDisbanded(val group: GroupId) : VoxEvent
    data class GroupMemberChanged(val group: GroupId, val member: ParticipantId, val joined: Boolean) : VoxEvent
    data class MuteChanged(val id: ParticipantId, val muted: Boolean, val by: ParticipantId?) : VoxEvent
    data class WebSessionOpened(val id: ParticipantId, val identity: Identity.WebUser) : VoxEvent

    /**
     * Raw voice frame from a speaker, before routing. Consumers (recording, custom processing) get the
     * encoded Opus frame; decoding is the consumer's job. Emitted on the voice thread - do not block.
     */
    class VoiceFrame(val speaker: ParticipantId, val sequence: Int, val opus: ByteArray, val whisper: Boolean) : VoxEvent
}
