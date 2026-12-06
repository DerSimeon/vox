package lol.simeon.vox.server

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.PermissionResolver
import lol.simeon.vox.api.Pose
import lol.simeon.vox.client.ConnectionState
import lol.simeon.vox.client.UdpClientTransport
import lol.simeon.vox.client.VoiceClient
import lol.simeon.vox.client.VoiceClientConfig
import lol.simeon.vox.codec.jvm.ConcentusCodecFactory
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.server.sim.FakeCapture
import lol.simeon.vox.server.sim.RecordingOutput
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Real sockets, real threads: server on 127.0.0.1 with an ephemeral port, two clients over loopback UDP. */
class UdpLoopbackTest {
    private class Peer(val name: String) {
        var id = ParticipantId(0)
        val capture = FakeCapture()
        val output = RecordingOutput()
        lateinit var client: VoiceClient
    }

    @Test
    fun `two clients talk over loopback udp`() {
        val peers = ConcurrentHashMap<ParticipantId, Peer>()
        lateinit var server: VoiceServer
        val backend = object : Backend {
            override fun sendControl(participant: ParticipantId, message: ControlMessage) {
                peers[participant]?.client?.handleControl(message)
            }
            override val permissions = PermissionResolver.ALLOW_ALL
        }
        server = VoiceServer(VoiceServerConfig(port = 0, bindAddress = "127.0.0.1"), backend)
        val udp = UdpEndpoint(server, "127.0.0.1", 0).start()
        server.config = server.config.copy(port = udp.localPort)
        server.start()
        val codec = ConcentusCodecFactory()

        fun connect(name: String, x: Double): Peer {
            val p = Peer(name)
            p.client = VoiceClient(
                config = VoiceClientConfig(helloIntervalMs = 100),
                codec = codec,
                output = p.output,
                control = { m -> server.handleControl(p.id, m) },
                transportFactory = UdpClientTransport,
            )
            p.client.setCapture(p.capture)
            p.id = server.addPlayer(UUID.randomUUID(), name)
            peers[p.id] = p
            p.client.start()
            p.client.announce("127.0.0.1")
            server.updatePositions(peers.values.associate { it.id to Pose("w", if (it === p) x else 0.0, 64.0, 0.0) }, 1)
            return p
        }

        val a = connect("A", 0.0)
        val b = connect("B", 3.0)
        server.updatePositions(mapOf(a.id to Pose("w", 0.0, 64.0, 0.0), b.id to Pose("w", 3.0, 64.0, 0.0)), 2)
        try {
            waitFor("both connected") { a.client.state == ConnectionState.CONNECTED && b.client.state == ConnectionState.CONNECTED }
            a.capture.speaking = true
            a.client.pushToTalkPressed = true
            waitFor("B hears A") { b.output.frames(a.id).size >= 10 }
            waitFor("rtt measured") { a.client.rttMs >= 0 }
            assertTrue(server.isTalking(a.id))
            a.client.pushToTalkPressed = false
            a.capture.speaking = false
            assertEquals(0, server.rejectedPackets.get())
            assertTrue(b.client.roster.participants.any { it.name == "A" })
        } finally {
            a.client.close()
            b.client.close()
            server.stop()
            udp.close()
        }
    }

    private fun waitFor(what: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(10)
        }
        error("timed out waiting for: $what")
    }
}
