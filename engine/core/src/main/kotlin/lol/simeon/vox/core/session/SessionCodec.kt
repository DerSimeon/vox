package lol.simeon.vox.core.session

import lol.simeon.vox.core.crypto.ReplayWindow
import lol.simeon.vox.core.crypto.SessionCipher
import lol.simeon.vox.core.protocol.DecodedPacket
import lol.simeon.vox.core.protocol.Direction
import lol.simeon.vox.core.protocol.PacketCodec
import lol.simeon.vox.core.protocol.PacketHeader
import lol.simeon.vox.core.protocol.ProtocolException
import lol.simeon.vox.core.protocol.VoicePacket
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/**
 * Per-session packet sealing/opening with outbound sequence numbering and inbound replay protection.
 * One instance per session per side. [encode] and [decode] each hold their own cipher so a session may
 * have one thread sending and another receiving.
 */
class SessionCodec internal constructor(
    val sessionId: Int,
    key: ByteArray,
    private val outbound: Direction,
    firstSequence: Int,
) {
    constructor(sessionId: Int, key: ByteArray, outbound: Direction) : this(sessionId, key, outbound, 0)

    private val sendCipher = SessionCipher(key)
    private val recvCipher = SessionCipher(key)
    private val nextSeq = AtomicInteger(firstSequence)
    private val replay = ReplayWindow()

    val sentCount: Int get() = nextSeq.get()

    /** True once the owner should replace this session's key; [encode] refuses outright at [SEQUENCE_LIMIT]. */
    val needsRekey: Boolean get() = Integer.toUnsignedLong(nextSeq.get()) >= REKEY_AFTER

    /** @throws IllegalStateException when the sequence space is used up (reusing it would reuse GCM nonces). */
    @Synchronized
    fun encode(packet: VoicePacket): ByteArray {
        val seq = nextSeq.get()
        check(Integer.toUnsignedLong(seq) < SEQUENCE_LIMIT) { "Session $sessionId exhausted its sequence space; rekey" }
        nextSeq.set(seq + 1)
        return PacketCodec.encode(packet, sessionId, seq, outbound, sendCipher)
    }

    /**
     * @throws ProtocolException on auth failure, replay, or malformed body.
     * @throws IllegalArgumentException when the header belongs to a different session.
     */
    fun decode(data: ByteBuffer, header: PacketHeader): DecodedPacket {
        require(header.sessionId == sessionId) { "Packet for session ${header.sessionId}, codec is $sessionId" }
        val decoded = synchronized(recvCipher) { PacketCodec.decode(data, header, outbound.opposite, recvCipher) }
        if (!replay.accept(header.sequence)) throw ProtocolException("Replayed packet seq=${header.sequence}")
        return decoded
    }

    companion object {
        /** Sequences are unsigned 32-bit; 0xFFFFFFFF is never sent, so the counter can never wrap back to 0. */
        const val SEQUENCE_LIMIT = 0xFFFF_FFFFL

        /** ~268M packets of headroom before [SEQUENCE_LIMIT]: days even for a server sending thousands per second. */
        const val REKEY_AFTER = 0xF000_0000L
    }
}
