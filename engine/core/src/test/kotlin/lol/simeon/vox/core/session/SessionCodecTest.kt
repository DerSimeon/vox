package lol.simeon.vox.core.session

import lol.simeon.vox.core.crypto.SessionCipher
import lol.simeon.vox.core.protocol.Direction
import lol.simeon.vox.core.protocol.VoicePacket
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionCodecTest {
    private val key = SessionCipher.randomKey()

    @Test
    fun `asks for a rekey well before the sequence space runs out`() {
        assertFalse(SessionCodec(1, key, Direction.SERVER_TO_CLIENT).needsRekey)
        val late = SessionCodec(1, key, Direction.SERVER_TO_CLIENT, SessionCodec.REKEY_AFTER.toInt())
        assertTrue(late.needsRekey)
    }

    @Test
    fun `never wraps the sequence back to zero`() {
        val codec = SessionCodec(1, key, Direction.SERVER_TO_CLIENT, (SessionCodec.SEQUENCE_LIMIT - 1).toInt())
        codec.encode(VoicePacket.Keepalive)
        assertFailsWith<IllegalStateException> { codec.encode(VoicePacket.Keepalive) }
        assertFailsWith<IllegalStateException> { codec.encode(VoicePacket.Keepalive) }
    }
}
