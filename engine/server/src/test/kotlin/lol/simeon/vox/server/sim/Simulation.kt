package lol.simeon.vox.server.sim

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.PermissionResolver
import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoxEvent
import lol.simeon.vox.client.ClientEvent
import lol.simeon.vox.client.ClientTransport
import lol.simeon.vox.client.VoiceClient
import lol.simeon.vox.client.VoiceClientConfig
import lol.simeon.vox.codec.jvm.ConcentusCodecFactory
import lol.simeon.vox.core.occlusion.BlockSampler
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.core.transport.PacketSink
import lol.simeon.vox.server.Backend
import lol.simeon.vox.server.VoiceExecutor
import lol.simeon.vox.server.VoiceServer
import lol.simeon.vox.server.VoiceServerConfig
import java.nio.ByteBuffer
import java.util.UUID

/**
 * In-process world: one [VoiceServer] on an inline executor, N [VoiceClient]s with fake audio devices,
 * a [SimulatedNetwork] between them and a [FakeClock] everyone shares. [step] advances 20 ms.
 */
class Simulation(
    serverConfig: VoiceServerConfig = VoiceServerConfig(),
    val world: BlockSampler? = null,
    permissions: PermissionResolver = PermissionResolver.ALLOW_ALL,
) {
    val clock = FakeClock()
    val network = SimulatedNetwork(clock)
    val events = ArrayList<VoxEvent>()
    val codec = ConcentusCodecFactory()

    inner class SimClient(val name: String, var pose: Pose?) {
        val uuid: UUID = UUID.nameUUIDFromBytes(name.toByteArray())
        var id = ParticipantId(0)
        val capture = FakeCapture()
        val output = RecordingOutput()
        val clientEvents = ArrayList<ClientEvent>()
        val controlReceived = ArrayList<ControlMessage>()
        var online = true

        val client: VoiceClient = VoiceClient(
            config = VoiceClientConfig(helloIntervalMs = 100, pingIntervalMs = 1000),
            codec = codec,
            output = output,
            control = { m -> if (online) server.handleControl(id, m) },
            transportFactory = ClientTransport.Factory { _, _, onReceive -> SimTransport(this, onReceive) },
            clock = clock,
            scheduler = null,
        ).also { it.addListener { e -> clientEvents += e }; it.setCapture(capture) }

        fun talk(on: Boolean) { capture.speaking = on; client.pushToTalkPressed = on }
    }

    inner class SimTransport(private val owner: SimClient, private val onReceive: (ByteBuffer) -> Unit) : ClientTransport {
        val toClient = PacketSink { data -> if (owner.online) network.send(data) { onReceive(ByteBuffer.wrap(it)) } }

        override fun send(data: ByteArray) {
            if (!owner.online) return
            network.send(data) { server.onDatagram(ByteBuffer.wrap(it), toClient) }
        }

        override fun close() = Unit
    }

    val clients = LinkedHashMap<ParticipantId, SimClient>()

    val backend: Backend = object : Backend {
        override fun sendControl(participant: ParticipantId, message: ControlMessage) {
            val c = clients[participant] ?: return
            c.controlReceived.add(message)
            c.client.handleControl(message)
        }
        override val permissions = permissions
        override val blockSampler get() = world
        override fun onEvent(event: VoxEvent) { events += event }
    }

    val server: VoiceServer = VoiceServer(serverConfig, backend, VoiceExecutor.Inline, clock).also { it.start() }

    private var tickCount = 0L

    fun join(name: String, pose: Pose?): SimClient {
        val c = SimClient(name, pose)
        c.id = server.addPlayer(c.uuid, name)
        clients[c.id] = c
        c.client.announce("localhost")
        return c
    }

    /** A browser session: registered through [VoiceServer.addWebUser] with its own control sink. */
    fun joinWeb(name: String, permissions: PermissionResolver = PermissionResolver.ALLOW_ALL): SimClient {
        val c = SimClient(name, null)
        c.id = server.addWebUser(name, null, permissions) { m -> c.controlReceived.add(m); c.client.handleControl(m) }
        clients[c.id] = c
        c.client.announce("localhost")
        return c
    }

    fun leave(c: SimClient) {
        server.removeParticipant(c.id)
        clients.remove(c.id)
        c.client.disconnect()
    }

    /** Advance one 20 ms frame. */
    fun step() {
        clock.advance(Protocol.FRAME_MS.toLong())
        tickCount++
        if (tickCount % 2 == 0L) {
            server.updatePositions(clients.values.mapNotNull { c -> c.pose?.let { c.id to it } }.toMap(), tickCount / 2)
        }
        for (c in clients.values) c.client.tick()
        network.pump()
        if (tickCount % 12 == 0L) server.tick()
    }

    fun step(frames: Int) = repeat(frames) { step() }

    /** Steps until every client is CONNECTED (or fails after [maxFrames]). */
    fun connectAll(maxFrames: Int = 200) {
        repeat(maxFrames) {
            step()
            if (clients.values.all { it.client.state == lol.simeon.vox.client.ConnectionState.CONNECTED }) return
        }
        error("clients did not connect: " + clients.values.map { "${it.name}=${it.client.state}" })
    }
}
