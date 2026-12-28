package lol.simeon.vox.server

import lol.simeon.vox.api.PermissionResolver
import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoxPermissions
import lol.simeon.vox.core.protocol.CallPhase
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.server.sim.Simulation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CallTest {
    private val sim = Simulation()
    private val a = sim.join("A", Pose("overworld", 0.0, 64.0, 0.0))
    private val b = sim.join("B", Pose("nether", 5000.0, 64.0, 0.0))
    private val nearA = sim.join("NearA", Pose("overworld", 2.0, 64.0, 0.0))

    private val avatar = ControlMessage.CallAvatar(10f, 5f, 0f, false, 1, 2, List(6) { "" })

    private fun send(from: Simulation.SimClient, message: ControlMessage) {
        sim.server.handleControl(from.id, message)
        sim.step(2)
    }

    private fun startCall() {
        sim.connectAll()
        send(a, ControlMessage.CallStart(b.id))
        send(b, ControlMessage.CallAccept)
    }

    private fun phases() = listOf(a, b, nearA).map { it.client.call.phase }

    @Test
    fun `call rings, connects any distance privately, and ends`() {
        sim.connectAll()
        send(a, ControlMessage.CallStart(b.id))
        assertEquals(listOf(CallPhase.OUTGOING, CallPhase.INCOMING, CallPhase.IDLE), phases())
        assertEquals(a.id, b.client.call.peer)
        send(b, ControlMessage.CallAccept)
        assertEquals(listOf(CallPhase.ACTIVE, CallPhase.ACTIVE, CallPhase.IDLE), phases())

        a.talk(true)
        sim.step(50)
        a.talk(false)
        sim.step(30)
        assertTrue(b.output.frames(a.id).size > 40, "peer hears the call across worlds")
        assertTrue(nearA.output.frames(a.id).isEmpty(), "bystanders do not")

        send(b, ControlMessage.CallEnd)
        assertEquals(List(3) { CallPhase.IDLE }, phases())
        a.talk(true)
        sim.step(50)
        assertTrue(nearA.output.frames(a.id).isNotEmpty(), "proximity voice is back")
        assertTrue(nearA.controlReceived.none { it is ControlMessage.CallState }, "nobody else learns about the call")
    }

    @Test
    fun `avatars reach only the peer of an active call`() {
        sim.connectAll()
        send(a, ControlMessage.CallStart(b.id))
        send(a, avatar)
        assertNull(b.client.callAvatar, "not while ringing")
        send(b, ControlMessage.CallAccept)
        send(a, avatar)
        assertEquals(avatar, b.client.callAvatar)
        assertNull(nearA.client.callAvatar)
        send(a, ControlMessage.CallEnd)
        assertNull(b.client.callAvatar)
    }

    @Test
    fun `decline, cancel and timeout stop the ringing`() {
        sim.connectAll()
        for (stop in listOf<() -> Unit>({ send(b, ControlMessage.CallEnd) }, { send(a, ControlMessage.CallEnd) }, { sim.step(1600) })) {
            send(a, ControlMessage.CallStart(b.id))
            assertEquals(CallPhase.INCOMING, b.client.call.phase)
            stop()
            assertEquals(List(3) { CallPhase.IDLE }, phases())
        }
    }

    @Test
    fun `third party gets busy and cannot disturb the call`() {
        startCall()
        send(nearA, ControlMessage.CallStart(b.id))
        send(nearA, ControlMessage.CallAccept)
        send(nearA, ControlMessage.CallEnd)
        assertEquals(listOf(CallPhase.ACTIVE, CallPhase.ACTIVE, CallPhase.IDLE), phases())
        assertTrue(nearA.controlReceived.any { it is ControlMessage.Notice && "busy" in it.text })
    }

    @Test
    fun `calling each other connects`() {
        sim.connectAll()
        send(a, ControlMessage.CallStart(b.id))
        send(b, ControlMessage.CallStart(a.id))
        assertEquals(listOf(CallPhase.ACTIVE, CallPhase.ACTIVE, CallPhase.IDLE), phases())
    }

    @Test
    fun `leaving the server ends the call`() {
        startCall()
        sim.leave(b)
        sim.step(2)
        assertEquals(CallPhase.IDLE, a.client.call.phase)
        assertNull(sim.server.participants[a.id]?.callPeer)
    }

    @Test
    fun `calls need the permission`() {
        val sim = Simulation(permissions = PermissionResolver { _, key -> key != VoxPermissions.CALL })
        val x = sim.join("X", null)
        val y = sim.join("Y", null)
        sim.connectAll()
        sim.server.handleControl(x.id, ControlMessage.CallStart(y.id))
        sim.step(2)
        assertEquals(CallPhase.IDLE, y.client.call.phase)
    }
}
