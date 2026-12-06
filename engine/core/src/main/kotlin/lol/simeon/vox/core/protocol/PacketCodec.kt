package lol.simeon.vox.core.protocol

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.VoiceCategory
import lol.simeon.vox.core.crypto.SessionCipher
import java.nio.ByteBuffer

/**
 * Serialises [VoicePacket]s into sealed datagrams and back. Stateless; sequence numbers and keys are
 * supplied by the session. Layout:
 *
 * ```
 * magic(2) version(1) type(1) sessionId(4) seq(4) | AES-GCM( body ) tag(16)
 * ```
 * The 12-byte header is GCM additional authenticated data. Nonce = sessionId(4) seq(4) direction(1) type(1) 0 0.
 */
object PacketCodec {

    fun encode(packet: VoicePacket, sessionId: Int, sequence: Int, direction: Direction, cipher: SessionCipher): ByteArray {
        val body = ByteBuffer.allocate(Protocol.MAX_PACKET_SIZE)
        writeBody(packet, body)
        body.flip()

        val header = ByteBuffer.allocate(Protocol.HEADER_SIZE)
        header.putShort(Protocol.MAGIC)
        header.put(Protocol.VERSION)
        header.put(packet.type.id.toByte())
        header.putInt(sessionId)
        header.putInt(sequence)
        val aad = header.array()

        val sealed = cipher.seal(nonce(sessionId, sequence, direction, packet.type), aad, body)
        val out = ByteArray(Protocol.HEADER_SIZE + sealed.size)
        System.arraycopy(aad, 0, out, 0, Protocol.HEADER_SIZE)
        System.arraycopy(sealed, 0, out, Protocol.HEADER_SIZE, sealed.size)
        return out
    }

    /** Reads the plaintext header only. Returns null if this is not a Vox packet. */
    fun peekHeader(data: ByteBuffer): PacketHeader? {
        if (data.remaining() < Protocol.HEADER_SIZE + Protocol.GCM_TAG_BYTES) return null
        val b = data.duplicate()
        if (b.getShort() != Protocol.MAGIC) return null
        if (b.get() != Protocol.VERSION) return null
        val type = PacketType.fromId(b.get().toInt() and 0xFF) ?: return null
        val sessionId = b.getInt()
        val seq = b.getInt()
        return PacketHeader(type, sessionId, seq)
    }

    /**
     * Authenticates + decodes. [cipher] must be the one for `header.sessionId`.
     * @throws ProtocolException on bad auth tag or malformed body.
     */
    fun decode(data: ByteBuffer, header: PacketHeader, direction: Direction, cipher: SessionCipher): DecodedPacket {
        val aad = ByteArray(Protocol.HEADER_SIZE).also { data.duplicate().get(it) }
        val sealed = data.duplicate().apply { position(position() + Protocol.HEADER_SIZE) }
        val body = cipher.open(nonce(header.sessionId, header.sequence, direction, header.type), aad, sealed)
            ?: throw ProtocolException("Authentication failed")
        val packet = try {
            readBody(header.type, body)
        } catch (e: ProtocolException) {
            throw e
        } catch (e: RuntimeException) {
            throw ProtocolException("Malformed ${header.type}: ${e.message}")
        }
        return DecodedPacket(header.sessionId, header.sequence, packet)
    }

    private fun nonce(sessionId: Int, seq: Int, direction: Direction, type: PacketType): ByteArray {
        val n = ByteBuffer.allocate(Protocol.GCM_NONCE_BYTES)
        n.putInt(sessionId).putInt(seq).put(direction.id).put(type.id.toByte()).putShort(0)
        return n.array()
    }

    private fun writeBody(p: VoicePacket, b: ByteBuffer) {
        when (p) {
            is VoicePacket.Hello -> b.putShort(p.protocolVersion.toShort()).putLong(p.clientTime)
            is VoicePacket.HelloAck -> b.putLong(p.serverTime)
            is VoicePacket.Ping -> b.putLong(p.clientTime)
            is VoicePacket.Pong -> b.putLong(p.clientTime).putLong(p.serverTime)
            VoicePacket.Keepalive -> Unit
            is VoicePacket.VoiceUp -> {
                b.putInt(p.sequence).put(p.flags.toByte())
                writeOpus(b, p.opus)
            }
            is VoicePacket.VoiceDown -> {
                val categoryByte = p.category.id or if (p.positional) POSITIONAL_BIT else 0
                b.putInt(p.speaker.value).putInt(p.sequence).put(categoryByte.toByte()).putFloat(p.gain)
                if (p.positional) b.putFloat(p.x).putFloat(p.y).putFloat(p.z)
                writeOpus(b, p.opus)
            }
            is VoicePacket.Bye -> b.put(p.reason.id.toByte())
        }
    }

    private fun readBody(type: PacketType, b: ByteBuffer): VoicePacket = when (type) {
        PacketType.HELLO -> VoicePacket.Hello(b.getShort().toInt() and 0xFFFF, b.getLong())
        PacketType.HELLO_ACK -> VoicePacket.HelloAck(b.getLong())
        PacketType.PING -> VoicePacket.Ping(b.getLong())
        PacketType.PONG -> VoicePacket.Pong(b.getLong(), b.getLong())
        PacketType.KEEPALIVE -> VoicePacket.Keepalive
        PacketType.VOICE_UP -> {
            val seq = b.getInt()
            val flags = b.get().toInt() and 0xFF
            VoicePacket.VoiceUp(seq, flags, readOpus(b))
        }
        PacketType.VOICE_DOWN -> {
            val speaker = ParticipantId(b.getInt())
            val seq = b.getInt()
            val categoryByte = b.get().toInt() and 0xFF
            val positional = categoryByte and POSITIONAL_BIT != 0
            val category = VoiceCategory.fromId(categoryByte and POSITIONAL_BIT.inv())
            val gain = b.getFloat()
            var x = 0f; var y = 0f; var z = 0f
            if (positional) { x = b.getFloat(); y = b.getFloat(); z = b.getFloat() }
            VoicePacket.VoiceDown(speaker, seq, category, positional, gain, x, y, z, readOpus(b))
        }
        PacketType.BYE -> VoicePacket.Bye(ByeReason.fromId(b.get().toInt()))
    }

    private const val POSITIONAL_BIT = 0x80

    private fun writeOpus(b: ByteBuffer, opus: ByteArray) {
        if (opus.size > Protocol.MAX_OPUS_FRAME) throw ProtocolException("Opus frame too large: ${opus.size}")
        b.putShort(opus.size.toShort()).put(opus)
    }

    private fun readOpus(b: ByteBuffer): ByteArray {
        val len = b.getShort().toInt() and 0xFFFF
        if (len > Protocol.MAX_OPUS_FRAME || len > b.remaining()) throw ProtocolException("Bad opus length $len")
        return ByteArray(len).also { b.get(it) }
    }
}
