package lol.simeon.vox.server

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.core.protocol.Direction
import lol.simeon.vox.core.session.SessionCodec
import lol.simeon.vox.core.transport.PacketSink

/** Server-side voice session of one participant. Owned by the voice thread. */
class VoiceSession(
    val participant: ParticipantId,
    val sessionId: Int,
    val key: ByteArray,
    createdAt: Long,
) {
    val codec = SessionCodec(sessionId, key, Direction.SERVER_TO_CLIENT)

    /** Set once the peer's Hello arrives; null while the datagram path is not established. */
    @Volatile
    var sink: PacketSink? = null

    var lastReceivedAt: Long = createdAt
    var lastVoiceAt: Long = 0
    var talking: Boolean = false
    var rttMs: Int = -1

    val connected: Boolean get() = sink != null

    fun send(data: ByteArray) {
        sink?.send(data)
    }
}
