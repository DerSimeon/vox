package lol.simeon.vox.core.protocol

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.VoiceCategory
import lol.simeon.vox.core.crypto.SessionCipher
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertContentEquals

class PacketCodecTest {
    private val key = SessionCipher.randomKey()
    private val sender = SessionCipher(key)
    private val receiver = SessionCipher(key)

    private var counter = 7

    private fun roundTrip(p: VoicePacket, seq: Int = counter++, sessionId: Int = 42): VoicePacket {
        val bytes = PacketCodec.encode(p, sessionId, seq, Direction.CLIENT_TO_SERVER, sender)
        val buf = ByteBuffer.wrap(bytes)
        val header = PacketCodec.peekHeader(buf) ?: error("header")
        assertEquals(p.type, header.type)
        assertEquals(sessionId, header.sessionId)
        assertEquals(seq, header.sequence)
        val decoded = PacketCodec.decode(buf, header, Direction.CLIENT_TO_SERVER, receiver)
        assertEquals(sessionId, decoded.sessionId)
        return decoded.packet
    }

    @Test
    fun `simple packets round trip`() {
        assertEquals(VoicePacket.Hello(1, 12345L), roundTrip(VoicePacket.Hello(1, 12345L)))
        assertEquals(VoicePacket.HelloAck(99L), roundTrip(VoicePacket.HelloAck(99L)))
        assertEquals(VoicePacket.Ping(5L), roundTrip(VoicePacket.Ping(5L)))
        assertEquals(VoicePacket.Pong(5L, 6L), roundTrip(VoicePacket.Pong(5L, 6L)))
        assertEquals(VoicePacket.Keepalive, roundTrip(VoicePacket.Keepalive))
        assertEquals(VoicePacket.Bye(ByeReason.KICKED), roundTrip(VoicePacket.Bye(ByeReason.KICKED)))
    }

    @Test
    fun `voice up round trips with flags and payload`() {
        val opus = ByteArray(160) { it.toByte() }
        val up = roundTrip(VoicePacket.VoiceUp(1234, VoiceFlags.WHISPER or VoiceFlags.CHANNEL, opus))
        assertIs<VoicePacket.VoiceUp>(up)
        assertEquals(1234, up.sequence)
        assertEquals(true, up.whisper)
        assertEquals(false, up.groupOnly)
        assertEquals(true, up.channel)
        assertContentEquals(opus, up.opus)
    }

    @Test
    fun `voice down carries position only for positional categories`() {
        val opus = ByteArray(80) { 1 }
        val prox = roundTrip(VoicePacket.VoiceDown(ParticipantId(3), 9, VoiceCategory.PROXIMITY, true, 0.5f, 1f, 2f, 3f, opus))
        assertIs<VoicePacket.VoiceDown>(prox)
        assertEquals(1f, prox.x); assertEquals(2f, prox.y); assertEquals(3f, prox.z)
        assertEquals(0.5f, prox.gain)
        assertEquals(ParticipantId(3), prox.speaker)

        val group = roundTrip(VoicePacket.VoiceDown(ParticipantId(3), 9, VoiceCategory.GROUP, false, 1f, 1f, 2f, 3f, opus))
        assertIs<VoicePacket.VoiceDown>(group)
        assertEquals(0f, group.x)
        val proxPacket = VoicePacket.VoiceDown(ParticipantId(3), 9, VoiceCategory.PROXIMITY, true, 1f, 1f, 2f, 3f, opus)
        val groupPacket = VoicePacket.VoiceDown(ParticipantId(3), 9, VoiceCategory.GROUP, false, 1f, 1f, 2f, 3f, opus)
        val sizeProx = PacketCodec.encode(proxPacket, 1, 1, Direction.SERVER_TO_CLIENT, sender).size
        val sizeGroup = PacketCodec.encode(groupPacket, 1, 2, Direction.SERVER_TO_CLIENT, sender).size
        assertEquals(12, sizeProx - sizeGroup)
    }

    @Test
    fun `tampered payload fails authentication`() {
        val bytes = PacketCodec.encode(VoicePacket.Ping(1), 1, 1, Direction.CLIENT_TO_SERVER, sender)
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
        val buf = ByteBuffer.wrap(bytes)
        val header = PacketCodec.peekHeader(buf)!!
        assertFailsWith<ProtocolException> { PacketCodec.decode(buf, header, Direction.CLIENT_TO_SERVER, receiver) }
    }

    @Test
    fun `tampered header fails authentication`() {
        val bytes = PacketCodec.encode(VoicePacket.Ping(1), 1, 1, Direction.CLIENT_TO_SERVER, sender)
        bytes[8] = 9 // sequence byte
        val buf = ByteBuffer.wrap(bytes)
        val header = PacketCodec.peekHeader(buf)!!
        assertFailsWith<ProtocolException> { PacketCodec.decode(buf, header, Direction.CLIENT_TO_SERVER, receiver) }
    }

    @Test
    fun `wrong direction or key fails`() {
        val bytes = PacketCodec.encode(VoicePacket.Ping(1), 1, 1, Direction.CLIENT_TO_SERVER, sender)
        val buf = ByteBuffer.wrap(bytes)
        val header = PacketCodec.peekHeader(buf)!!
        assertFailsWith<ProtocolException> { PacketCodec.decode(buf, header, Direction.SERVER_TO_CLIENT, receiver) }
        val otherKey = SessionCipher(SessionCipher.randomKey())
        assertFailsWith<ProtocolException> { PacketCodec.decode(buf, header, Direction.CLIENT_TO_SERVER, otherKey) }
    }

    @Test
    fun `garbage is rejected by peekHeader`() {
        assertNull(PacketCodec.peekHeader(ByteBuffer.wrap(ByteArray(3))))
        assertNull(PacketCodec.peekHeader(ByteBuffer.wrap(ByteArray(64) { 0x11 })))
        val bytes = PacketCodec.encode(VoicePacket.Ping(1), 1, 1, Direction.CLIENT_TO_SERVER, sender)
        bytes[3] = 99 // unknown type
        assertNull(PacketCodec.peekHeader(ByteBuffer.wrap(bytes)))
    }

    @Test
    fun `oversized opus frame is refused`() {
        assertFailsWith<ProtocolException> {
            PacketCodec.encode(VoicePacket.VoiceUp(1, 0, ByteArray(Protocol.MAX_OPUS_FRAME + 1)), 1, 1, Direction.CLIENT_TO_SERVER, sender)
        }
    }
}
