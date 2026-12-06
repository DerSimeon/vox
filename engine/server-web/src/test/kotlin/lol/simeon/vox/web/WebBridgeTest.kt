package lol.simeon.vox.web

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.PermissionResolver
import lol.simeon.vox.api.VoxEvent
import lol.simeon.vox.api.VoxPermissions
import lol.simeon.vox.codec.jvm.ConcentusCodecFactory
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.protocol.Direction
import lol.simeon.vox.core.protocol.PacketCodec
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.core.protocol.VoicePacket
import lol.simeon.vox.core.session.SessionCodec
import lol.simeon.vox.core.testing.Signals
import lol.simeon.vox.server.Backend
import lol.simeon.vox.server.VoiceServer
import lol.simeon.vox.server.VoiceServerConfig
import lol.simeon.vox.server.web.WebBridgeConfig
import lol.simeon.vox.server.web.WebGrant
import lol.simeon.vox.server.web.WebTokenStore
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Real Netty, real WebRTC (loopback): a stand-in browser authenticates, opens the DataChannel and talks. */
class WebBridgeTest {
    private val events = CopyOnWriteArrayList<VoxEvent>()
    private val backend = object : Backend {
        override fun sendControl(participant: ParticipantId, message: ControlMessage) = Unit
        override val permissions = PermissionResolver.ALLOW_ALL
        override fun onEvent(event: VoxEvent) { events += event }
    }

    @Test
    fun `browser session end to end over websocket and datachannel`() {
        val server = VoiceServer(VoiceServerConfig(), backend).also { it.start() }
        val tokens = WebTokenStore(60_000)
        val bridge = WebBridge()
        bridge.start(server, WebBridgeConfig(bindAddress = "127.0.0.1", port = 0, udpPortMin = 0, udpPortMax = 0), tokens)
        val browser = BrowserStandIn("ws://127.0.0.1:${bridge.port}/ws")
        try {
            browser.connect()

            // bad token is refused, good one is single-use
            assertEquals("error", browser.auth("nope").get("type").asString)
            val token = tokens.issue(WebGrant(UUID.randomUUID(), "admin", setOf(VoxPermissions.TALK, VoxPermissions.ADMIN_SPECTATE), 0))
            val welcome = browser.auth(token)
            assertEquals("welcome", welcome.get("type").asString)
            assertEquals("admin", welcome.get("name").asString)
            val participant = ParticipantId(welcome.get("participant").asInt)
            assertTrue(tokens.redeem(token) == null, "token consumed")

            // control channel: ClientHello -> ServerInfo with session secret
            browser.sendControl(ControlMessage.ClientHello(Protocol.VERSION.toInt(), "test-browser"))
            val info = generateSequence { browser.control.poll(5, TimeUnit.SECONDS) }
                .first { it is ControlMessage.ServerInfo } as ControlMessage.ServerInfo
            assertEquals(participant, info.participantId)

            // WebRTC: DataChannel up, then Vox Hello over it, HelloAck back
            browser.openDataChannel()
            val session = SessionCodec(info.sessionId, info.secret, Direction.CLIENT_TO_SERVER)
            browser.sendDatagram(session.encode(VoicePacket.Hello(Protocol.VERSION.toInt(), 1L)))
            val ackBytes = assertNotNull(browser.datagrams.poll(5, TimeUnit.SECONDS), "HelloAck")
            val buf = ByteBuffer.wrap(ackBytes)
            val header = assertNotNull(PacketCodec.peekHeader(buf))
            assertIs<VoicePacket.HelloAck>(session.decode(buf, header).packet)
            assertTrue(server.isConnected(participant))

            // talk: server sees the frames
            val encoder = ConcentusCodecFactory().createEncoder()
            repeat(10) { browser.sendDatagram(session.encode(VoicePacket.VoiceUp(it, 0, encoder.encode(Signals.sine())))) }
            waitFor("talk event") { events.any { it is VoxEvent.TalkStarted && it.id == participant } }
            // unreliable channel: allow a little loss, but most frames must arrive
            waitFor("voice frames") { events.count { it is VoxEvent.VoiceFrame } >= 7 }
            assertEquals(1, bridge.sessionCount)
        } finally {
            browser.close()
            waitFor("session gone") { bridge.sessionCount == 0 }
            bridge.stop()
            server.stop()
        }
    }

    private fun waitFor(what: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(20)
        }
        error("timed out waiting for $what")
    }
}
