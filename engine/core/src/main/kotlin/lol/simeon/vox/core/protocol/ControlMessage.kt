package lol.simeon.vox.core.protocol

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.GroupId
import lol.simeon.vox.api.ParticipantId
import java.util.UUID

/**
 * Reliable, ordered control messages. Carried by the Minecraft connection (custom payload / plugin
 * messaging channel `vox:ctrl`) for mod clients and by the WebSocket for web clients.
 * Same bytes on every platform: see [ControlCodec].
 */
sealed interface ControlMessage {
    val id: Int

    // ---- server -> client ------------------------------------------------------------------------------

    /** Sent once the server accepts the client. Contains everything needed to open the voice session. */
    data class ServerInfo(
        val sessionId: Int,
        /** 16-byte AES key. Only ever travels over the already-encrypted game connection / TLS WebSocket. */
        val secret: ByteArray,
        /** Empty = use the host the client connected to. */
        val voiceHost: String,
        val voicePort: Int,
        val participantId: ParticipantId,
        val settings: VoiceSettings,
        val serverVersion: String,
    ) : ControlMessage {
        override val id get() = 1
        override fun equals(other: Any?) = other is ServerInfo && other.sessionId == sessionId && other.secret.contentEquals(secret) &&
            other.voiceHost == voiceHost && other.voicePort == voicePort && other.participantId == participantId &&
            other.settings == settings && other.serverVersion == serverVersion
        override fun hashCode() = sessionId
    }

    /** Roster entry: add or update. Clients map [ParticipantId] in voice packets to names via these. */
    data class ParticipantInfo(
        val participant: ParticipantId,
        val player: UUID?,
        val name: String,
        val muted: Boolean,
        val group: GroupId?,
    ) : ControlMessage {
        override val id get() = 2
    }

    data class ParticipantRemoved(val participant: ParticipantId) : ControlMessage {
        override val id get() = 3
    }

    data class GroupState(
        val group: GroupId,
        val name: String,
        val owner: ParticipantId?,
        val isolated: Boolean,
        val hasPassword: Boolean,
        val members: List<ParticipantId>,
    ) : ControlMessage {
        override val id get() = 4
    }

    data class GroupRemoved(val group: GroupId) : ControlMessage {
        override val id get() = 5
    }

    /** The receiving participant's own state. */
    data class SelfState(
        val group: GroupId?,
        val channels: Set<ChannelId>,
        val muted: Boolean,
        val canTalk: Boolean,
        val canWhisper: Boolean,
        val canCreateGroups: Boolean,
        val isAdmin: Boolean,
    ) : ControlMessage {
        override val id get() = 6
    }

    data class ChannelList(val channels: List<ChannelInfo>) : ControlMessage {
        override val id get() = 7
    }

    /** Human-readable notice for the user (errors, join/leave confirmations). */
    data class Notice(val level: NoticeLevel, val text: String) : ControlMessage {
        override val id get() = 8
    }

    /** Server asks the client to close the voice session (kick, reconfigure, shutdown). */
    data class Disconnect(val reason: String) : ControlMessage {
        override val id get() = 9
    }

    /** Every volume category on this server (built-in and addon). Sent on connect and when addons add one. */
    data class CategoryList(val categories: List<CategoryInfo>) : ControlMessage {
        override val id get() = 10
    }

    /** The receiver's own 1:1 call. [peer] is null when [phase] is IDLE. */
    data class CallState(val phase: CallPhase, val peer: ParticipantId?) : ControlMessage {
        override val id get() = 11
    }

    /**
     * How a caller looks right now. Sent by the client a few times per second during a call and relayed
     * unchanged to the peer, who draws it; the only message that travels in both directions.
     */
    data class CallAvatar(
        /** Head rotation relative to the body, degrees. */
        val headYaw: Float,
        val pitch: Float,
        val walkSpeed: Float,
        val crouching: Boolean,
        /** Backdrop gradient (RGB), taken from the sky and fog around the player. */
        val skyColor: Int,
        val fogColor: Int,
        /** Item ids: head, chest, legs, feet, main hand, off hand. Empty string = nothing. */
        val equipment: List<String>,
    ) : ControlMessage {
        override val id get() = 12
    }

    // ---- client -> server ------------------------------------------------------------------------------

    data class ClientHello(val protocolVersion: Int, val clientVersion: String) : ControlMessage {
        override val id get() = 32
    }

    data class GroupCreate(val name: String, val password: String?, val isolated: Boolean) : ControlMessage {
        override val id get() = 33
    }

    data class GroupJoin(val group: GroupId, val password: String?) : ControlMessage {
        override val id get() = 34
    }

    data object GroupLeave : ControlMessage {
        override val id get() = 35
    }

    data class ChannelJoin(val channel: ChannelId) : ControlMessage {
        override val id get() = 36
    }

    data class ChannelLeave(val channel: ChannelId) : ControlMessage {
        override val id get() = 37
    }

    /** Channel that receives frames flagged with [VoiceFlags.CHANNEL]. Null = none. */
    data class ChannelSelect(val channel: ChannelId?) : ControlMessage {
        override val id get() = 39
    }

    /** Client-side per-speaker volume; mirrored to the server so it applies to web spectators too. */
    data class SetLocalVolume(val speaker: ParticipantId, val gain: Float) : ControlMessage {
        override val id get() = 38
    }

    data class CallStart(val target: ParticipantId) : ControlMessage {
        override val id get() = 40
    }

    data object CallAccept : ControlMessage {
        override val id get() = 41
    }

    /** Hang up, cancel or decline. */
    data object CallEnd : ControlMessage {
        override val id get() = 42
    }

    // ---- web client only ---------------------------------------------------------------------------------

    /** Listen through another participant's ears; receive exactly what they receive. */
    data class WebSpectate(val target: UUID?) : ControlMessage {
        override val id get() = 64
    }

    /** Place the web user at a fixed world position as a virtual participant. */
    data class WebVirtualPosition(val world: String, val x: Double, val y: Double, val z: Double) : ControlMessage {
        override val id get() = 65
    }

    /** Talk to everyone (GLOBAL category). Requires admin permission. */
    data class WebBroadcast(val enabled: Boolean) : ControlMessage {
        override val id get() = 66
    }
}
