package lol.simeon.vox.server

import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoiceCategory
import lol.simeon.vox.api.VoxEvent
import lol.simeon.vox.api.VoxPermissions
import lol.simeon.vox.client.ClientEvent
import lol.simeon.vox.client.ConnectionState
import lol.simeon.vox.client.TalkTarget
import lol.simeon.vox.core.audio.GainCurve
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.routing.RoutingConfig
import lol.simeon.vox.server.sim.Simulation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EndToEndTest {
    private fun pose(x: Double) = Pose("overworld", x, 64.0, 0.0)

    private fun routing() = RoutingConfig(maxDistance = 20.0, whisperDistance = 5.0, gainCurve = GainCurve.linear(0.0))

    @Test
    fun `handshake connects clients and delivers roster`() {
        val sim = Simulation(VoiceServerConfig(routing = routing()))
        val a = sim.join("A", pose(0.0))
        val b = sim.join("B", pose(3.0))
        sim.connectAll()
        assertEquals(ConnectionState.CONNECTED, a.client.state)
        assertTrue(a.client.roster.participants.any { it.name == "B" })
        assertTrue(b.client.roster.participants.any { it.name == "A" })
        assertTrue(a.client.roster.self.canTalk)
        assertTrue(sim.events.filterIsInstance<VoxEvent.ParticipantJoined>().size == 2)
        assertEquals(0, sim.server.rejectedPackets.get())
    }

    @Test
    fun `proximity voice reaches near listener with position, not far one`() {
        val sim = Simulation(VoiceServerConfig(routing = routing()))
        val a = sim.join("A", pose(0.0))
        val near = sim.join("Near", pose(5.0))
        val far = sim.join("Far", pose(50.0))
        sim.connectAll()

        a.talk(true)
        sim.step(50)
        a.talk(false)
        sim.step(30)

        val heard = near.output.frames(a.id)
        assertTrue(heard.size in 48..58, "near heard ${heard.size} frames (50 sent + short PLC tail)")
        assertEquals(VoiceCategory.PROXIMITY, heard.first().params.category)
        assertEquals(0.75f, heard.first().params.gain, 0.02f)
        assertEquals(0f, heard.first().params.x)
        assertTrue(heard.map { it.rms }.max() > 1000, "decoded audio is not silence")
        assertTrue(far.output.frames(a.id).isEmpty())
        assertTrue(a.output.frames(a.id).isEmpty(), "no self echo")
        assertTrue(near.clientEvents.any { it is ClientEvent.SpeakerStarted && it.speaker == a.id })
        assertTrue(near.clientEvents.any { it is ClientEvent.SpeakerStopped && it.speaker == a.id })
        assertTrue(sim.events.any { it is VoxEvent.TalkStarted && it.id == a.id })
        assertTrue(sim.events.any { it is VoxEvent.TalkStopped && it.id == a.id })
    }

    @Test
    fun `lossy jittery network still plays continuous audio`() {
        val sim = Simulation(VoiceServerConfig(routing = routing()))
        sim.network.lossPercent = 10
        sim.network.jitterMs = 30
        sim.network.duplicatePercent = 3
        val a = sim.join("A", pose(0.0))
        val b = sim.join("B", pose(1.0))
        sim.connectAll()

        a.talk(true)
        sim.step(200)
        a.talk(false)
        sim.step(40)

        val stream = b.client.speakers[a.id]!!
        val played = b.output.frames(a.id).size
        assertTrue(played in 195..215, "played $played frames incl. PLC")
        assertTrue(stream.lost > 0, "some frames were concealed")
        assertTrue(stream.received > 150)
        assertTrue(b.output.frames(a.id).count { it.rms > 500 } > 150, "most frames carry audio")
        // duplicated datagrams are rejected by the replay window (counted), nothing else is
        assertTrue(sim.server.rejectedPackets.get() in 1..30, "rejected ${sim.server.rejectedPackets.get()}")
    }

    @Test
    fun `whisper shrinks range`() {
        val sim = Simulation(VoiceServerConfig(routing = routing()))
        val a = sim.join("A", pose(0.0))
        val b = sim.join("B", pose(8.0))
        sim.connectAll()
        a.client.whisperPressed = true
        a.talk(true)
        sim.step(30)
        assertTrue(b.output.frames(a.id).isEmpty())
        a.client.whisperPressed = false
        sim.step(30)
        assertTrue(b.output.frames(a.id).isNotEmpty())
    }

    @Test
    fun `isolated group hides members from proximity and group-only flag works`() {
        val sim = Simulation(VoiceServerConfig(routing = routing()))
        val a = sim.join("A", pose(0.0))
        val b = sim.join("B", pose(300.0))
        val c = sim.join("C", pose(2.0))
        sim.connectAll()

        sim.server.handleControl(a.id, ControlMessage.GroupCreate("party", "pw", isolated = true))
        sim.step(2)
        val group = a.client.roster.myGroup()!!
        sim.server.handleControl(b.id, ControlMessage.GroupJoin(group.group, "wrong"))
        sim.step(2)
        assertTrue(b.controlReceived.any { it is ControlMessage.Notice && it.text.contains("password") })
        sim.server.handleControl(b.id, ControlMessage.GroupJoin(group.group, "pw"))
        sim.step(2)
        assertEquals(group.group, b.client.roster.self.group)
        assertEquals(2, c.client.roster.group(group.group)!!.members.size)

        a.talk(true)
        sim.step(30)
        assertTrue(b.output.frames(a.id).isNotEmpty())
        assertEquals(VoiceCategory.GROUP, b.output.frames(a.id).first().params.category)
        assertTrue(c.output.frames(a.id).isEmpty(), "isolated group: nearby C hears nothing")
        a.talk(false)
        sim.step(30)

        sim.server.handleControl(a.id, ControlMessage.GroupLeave)
        sim.server.handleControl(b.id, ControlMessage.GroupLeave)
        sim.step(2)
        sim.server.handleControl(a.id, ControlMessage.GroupCreate("open", null, isolated = false))
        sim.step(2)
        sim.server.handleControl(b.id, ControlMessage.GroupJoin(a.client.roster.self.group!!, null))
        sim.step(2)
        c.output.clear(); b.output.clear()
        a.client.talkTarget = TalkTarget.GROUP_ONLY
        a.talk(true)
        sim.step(30)
        assertTrue(b.output.frames(a.id).isNotEmpty())
        assertTrue(c.output.frames(a.id).isEmpty(), "group-only: C hears nothing")
        a.client.talkTarget = TalkTarget.PROXIMITY
        sim.step(30)
        assertTrue(c.output.frames(a.id).isNotEmpty(), "back to proximity: C hears A")
    }

    @Test
    fun `server mute silences speaker and is visible in roster`() {
        val sim = Simulation(VoiceServerConfig(routing = routing()))
        val a = sim.join("A", pose(0.0))
        val b = sim.join("B", pose(1.0))
        sim.connectAll()
        sim.server.setMuted(a.id, true)
        sim.step(2)
        assertTrue(b.client.roster.participant(a.id)!!.muted)
        assertTrue(a.client.roster.self.muted)
        a.talk(true)
        sim.step(30)
        assertTrue(b.output.frames(a.id).isEmpty())
        sim.server.setMuted(a.id, false)
        sim.step(30)
        assertTrue(b.output.frames(a.id).isNotEmpty())
    }

    @Test
    fun `no talk permission drops frames server side`() {
        val sim = Simulation(VoiceServerConfig(routing = routing()), permissions = { _, p -> p != VoxPermissions.TALK })
        val a = sim.join("A", pose(0.0))
        val b = sim.join("B", pose(1.0))
        sim.connectAll()
        // client honours canTalk = false and does not even transmit
        a.talk(true)
        sim.step(30)
        assertTrue(b.output.frames(a.id).isEmpty())
        assertTrue(a.clientEvents.none { it is ClientEvent.Transmitting && it.active })
    }

    @Test
    fun `datagram timeout reconnects transparently`() {
        val sim = Simulation(VoiceServerConfig(routing = routing(), timeoutMs = 1000))
        val a = sim.join("A", pose(0.0))
        val b = sim.join("B", pose(1.0))
        sim.connectAll()
        a.online = false
        sim.step(100) // 2 s
        assertTrue(!sim.server.isConnected(a.id), "server dropped A's datagram path")
        a.online = true
        sim.step(100)
        assertEquals(ConnectionState.CONNECTED, a.client.state)
        assertTrue(sim.server.isConnected(a.id))
        a.talk(true)
        sim.step(30)
        assertTrue(b.output.frames(a.id).isNotEmpty())
    }

    @Test
    fun `leaving participant is removed everywhere`() {
        val sim = Simulation(VoiceServerConfig(routing = routing()))
        val a = sim.join("A", pose(0.0))
        val b = sim.join("B", pose(1.0))
        sim.connectAll()
        sim.leave(a)
        sim.step(5)
        assertTrue(b.client.roster.participants.none { it.name == "A" })
        assertTrue(sim.events.any { it is VoxEvent.ParticipantLeft && it.id == a.id })
        assertEquals(ConnectionState.DISCONNECTED, a.client.state)
    }
}
