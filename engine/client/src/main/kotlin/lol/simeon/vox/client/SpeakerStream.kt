package lol.simeon.vox.client

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.core.audio.JitterBuffer
import lol.simeon.vox.core.audio.OpusDecoder
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.core.protocol.VoicePacket
import kotlin.math.abs

/** Receive side of one remote speaker: jitter buffer + decoder + last known spatial parameters. */
class SpeakerStream(
    val speaker: ParticipantId,
    private val decoder: OpusDecoder,
    private val jitter: JitterBuffer,
) : AutoCloseable {
    private val pcm = ShortArray(Protocol.FRAME_SAMPLES)

    @Volatile
    var params: SpatialParams? = null
        private set

    @Volatile
    var lastPacketAt: Long = 0
        private set

    /** Peak of the last decoded frame, 0..1. */
    @Volatile
    var level: Float = 0f
        private set

    val active: Boolean get() = jitter.isActive
    val buffered: Int get() = jitter.buffered
    val lost: Long get() = jitter.lostCount
    val received: Long get() = jitter.receivedCount

    fun push(packet: VoicePacket.VoiceDown, now: Long) {
        params = SpatialParams(packet.category, packet.positional, packet.x, packet.y, packet.z, packet.gain)
        lastPacketAt = now
        jitter.push(packet.sequence, packet.opus)
    }

    /** Pulls one frame worth of audio, or null if the speaker is silent. */
    fun pull(): ShortArray? = when (val p = jitter.pull()) {
        is JitterBuffer.Pull.Frame -> pcm.also { decoder.decode(p.data, it) }
        is JitterBuffer.Pull.Lost -> pcm.also { decoder.decode(p.fecSource, it, fec = p.fecSource != null) }
        JitterBuffer.Pull.Idle -> null
    }.also { frame -> level = (frame?.maxOf { abs(it.toInt()) } ?: 0) / 32768f }

    override fun close() = decoder.close()
}
