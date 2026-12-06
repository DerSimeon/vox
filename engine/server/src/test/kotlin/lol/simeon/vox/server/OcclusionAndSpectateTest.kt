package lol.simeon.vox.server

import lol.simeon.vox.api.AudioSource
import lol.simeon.vox.api.PermissionResolver
import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoiceCategory
import lol.simeon.vox.client.ConnectionState
import lol.simeon.vox.core.audio.GainCurve
import lol.simeon.vox.core.occlusion.OcclusionConfig
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.core.routing.RoutingConfig
import lol.simeon.vox.core.testing.FakeWorld
import lol.simeon.vox.server.sim.Simulation
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OcclusionAndSpectateTest {
    private fun pose(x: Double) = Pose("overworld", x, 64.5, 0.5)
    private fun routing() = RoutingConfig(maxDistance = 20.0, gainCurve = GainCurve.linear(0.0))

    @Test
    fun `wall between players muffles, removing it restores`() {
        val world = FakeWorld()
        val sim = Simulation(VoiceServerConfig(routing = routing(), occlusion = OcclusionConfig(strength = 1f, cacheTtlMs = 100)), world)
        val a = sim.join("A", pose(0.5))
        val b = sim.join("B", pose(10.5))
        sim.connectAll()
        a.talk(true)
        sim.step(20)
        val open = b.output.frames(a.id).last().params.gain
        assertEquals(0.5f, open, 0.02f)

        world.wallX(5, 60, 70, -5, 5, dampening = 1.0f)
        sim.step(20)
        val walled = b.output.frames(a.id).last().params.gain
        assertTrue(walled < open * 0.5f, "walled gain $walled vs open $open")

        world.wallX(5, 60, 70, -5, 5, dampening = 0f)
        sim.step(20)
        assertEquals(open, b.output.frames(a.id).last().params.gain, 0.02f)
    }

    @Test
    fun `web spectator hears target and what target hears, can talk at virtual position`() {
        val sim = Simulation(VoiceServerConfig(routing = routing()))
        val a = sim.join("A", pose(0.5))
        val b = sim.join("B", pose(5.5))
        val admin = sim.joinWeb("admin")
        sim.connectAll()
        sim.server.handleControl(admin.id, ControlMessage.WebSpectate(a.uuid))
        sim.step(2)

        b.talk(true)
        sim.step(20)
        b.talk(false)
        sim.step(10)
        val heard = admin.output.frames(b.id)
        assertTrue(heard.isNotEmpty(), "spectator hears what A hears")
        assertEquals(VoiceCategory.SPECTATE, heard.first().params.category)
        assertEquals(a.output.frames(b.id).first().params.gain, heard.first().params.gain)

        a.talk(true)
        sim.step(20)
        a.talk(false)
        sim.step(10)
        assertTrue(admin.output.frames(a.id).isNotEmpty(), "spectator hears A talk")
        assertEquals(1f, admin.output.frames(a.id).first().params.gain)

        // stop spectating, stand next to B and talk
        sim.server.handleControl(admin.id, ControlMessage.WebSpectate(null))
        sim.server.handleControl(admin.id, ControlMessage.WebVirtualPosition("overworld", 6.5, 64.5, 0.5))
        sim.step(4)
        admin.talk(true)
        sim.step(20)
        assertTrue(b.output.frames(admin.id).isNotEmpty(), "B hears the virtual admin")
        assertEquals(6.5f, b.output.frames(admin.id).first().params.x)
        assertTrue(a.output.frames(admin.id).isNotEmpty())
    }

    @Test
    fun `broadcast needs permission and reaches everyone`() {
        val perms = PermissionResolver { id, p -> p != lol.simeon.vox.api.VoxPermissions.GLOBAL_TALK || id.value == 3 }
        val sim = Simulation(VoiceServerConfig(routing = routing()), permissions = perms)
        val a = sim.join("A", pose(0.5))
        val far = sim.join("Far", Pose("nether", 999.0, 64.0, 0.0))
        val admin = sim.joinWeb("admin")
        sim.connectAll()
        sim.server.handleControl(a.id, ControlMessage.WebBroadcast(true))
        sim.step(2)
        assertTrue(a.controlReceived.any { it is ControlMessage.Notice && it.text.contains("broadcast") })
        sim.server.handleControl(admin.id, ControlMessage.WebBroadcast(true))
        sim.step(2)
        admin.talk(true)
        sim.step(20)
        assertEquals(VoiceCategory.GLOBAL, far.output.frames(admin.id).first().params.category)
        assertEquals(VoiceCategory.GLOBAL, a.output.frames(admin.id).first().params.category)
    }

    @Test
    fun `audio source is routed like a positional speaker`() {
        val sim = Simulation(VoiceServerConfig(routing = routing()))
        val a = sim.join("A", pose(0.5))
        val far = sim.join("Far", pose(100.0))
        sim.connectAll()
        val encoder = sim.codec.createEncoder()
        var phase = 0
        val source = object : AudioSource {
            override val name = "radio"
            override val pose = Pose("overworld", 4.5, 64.5, 0.5)
            override val category = VoiceCategory.PROXIMITY
            override val maxDistance: Double? = null
            override fun nextFrame(): ByteArray {
                val pcm = ShortArray(Protocol.FRAME_SAMPLES) { i -> (sin(2 * PI * 220 * (phase + i) / 48000.0) * 12000).toInt().toShort() }
                phase += Protocol.FRAME_SAMPLES
                return encoder.encode(pcm)
            }
        }
        val id = sim.server.registerAudioSource(source)
        sim.step(2)
        repeat(30) { sim.server.tickSources(); sim.step() }
        val heard = a.output.frames(id)
        assertTrue(heard.size > 20, "heard ${heard.size}")
        assertEquals(4.5f, heard.first().params.x)
        assertTrue(far.output.frames(id).isEmpty())
        assertEquals("radio", a.client.roster.name(id))
        assertEquals(ConnectionState.CONNECTED, a.client.state)
    }
}
