package lol.simeon.vox.server

import lol.simeon.vox.api.MicrophoneHandler
import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoiceCategory
import lol.simeon.vox.core.audio.GainCurve
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.core.routing.RoutingConfig
import lol.simeon.vox.server.sim.Simulation
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The addon hooks a roleplay server needs: mute/deafen, voice ranges, radio and phone streams, own sliders. */
class AddonApiTest {
    private fun pose(x: Double) = Pose("overworld", x, 64.5, 0.5)
    private fun sim() = Simulation(VoiceServerConfig(routing = RoutingConfig(maxDistance = 48.0, gainCurve = GainCurve.linear(0.0))))

    private fun tone(sim: Simulation): () -> ByteArray {
        val encoder = sim.codec.createEncoder()
        var phase = 0
        return {
            val pcm = ShortArray(Protocol.FRAME_SAMPLES) { i -> (sin(2 * PI * 220 * (phase + i) / 48000.0) * 12000).toInt().toShort() }
            phase += Protocol.FRAME_SAMPLES
            encoder.encode(pcm)
        }
    }

    @Test
    fun `cancelled microphone frames reach nobody and stop the chain`() {
        val sim = sim()
        val api = EngineVoxApi(sim.server, "test")
        val a = sim.join("A", pose(0.5))
        val b = sim.join("B", pose(5.5))
        sim.connectAll()
        var lowSeen = 0
        api.addMicrophoneHandler(MicrophoneHandler { lowSeen++ }, priority = -100)
        api.addMicrophoneHandler(MicrophoneHandler { if (it.speaker == a.id) it.cancelled = true }, priority = 10)
        a.talk(true)
        sim.step(20)
        assertTrue(b.output.frames(a.id).isEmpty())
        assertEquals(0, lowSeen)
        assertFalse(sim.server.isTalking(a.id))
    }

    @Test
    fun `handler sets range per frame`() {
        val sim = sim()
        val api = EngineVoxApi(sim.server, "test")
        val a = sim.join("A", pose(0.5))
        val b = sim.join("B", pose(10.5))
        sim.connectAll()
        var range = 3.0
        api.addMicrophoneHandler({ it.maxDistance = range })
        a.talk(true)
        sim.step(20)
        assertTrue(b.output.frames(a.id).isEmpty(), "whisper range 3 must not reach 10 blocks")
        range = 16.0
        sim.step(20)
        assertTrue(b.output.frames(a.id).isNotEmpty())
    }

    @Test
    fun `deafened listener hears nothing`() {
        val sim = sim()
        val api = EngineVoxApi(sim.server, "test")
        val a = sim.join("A", pose(0.5))
        val b = sim.join("B", pose(5.5))
        sim.connectAll()
        api.setDeafened(b.id, true)
        a.talk(true)
        sim.step(20)
        assertTrue(b.output.frames(a.id).isEmpty())
    }

    @Test
    fun `radio stream goes only to its listeners, in its own category and slider`() {
        val sim = sim()
        val api = EngineVoxApi(sim.server, "test")
        val speaker = sim.join("Speaker", pose(0.5))
        val farRadio = sim.join("FarRadio", pose(500.0))
        val nearby = sim.join("Nearby", pose(3.5))
        val admin = sim.joinWeb("admin")
        sim.connectAll()
        sim.server.handleControl(admin.id, ControlMessage.WebSpectate(farRadio.uuid))
        val radio = api.registerCategory("radio", "Radio")
        assertEquals(radio, api.registerCategory("radio", "Radio"), "registration is idempotent")
        val stream = api.createStream("radio:speaker", radio)
        farRadio.client.config = farRadio.client.config.copy(categoryVolumes = mapOf("radio" to 0.5f))
        sim.step(2)

        val next = tone(sim)
        repeat(30) { api.sendFrame(stream, next(), listOf(farRadio.id)); sim.step() }

        val heard = farRadio.output.frames(stream)
        assertTrue(heard.size > 20, "heard ${heard.size}")
        assertEquals(radio, heard.first().params.category)
        assertFalse(heard.first().params.positional)
        assertEquals(0.5f, heard.first().params.gain, 0.001f)
        assertTrue(nearby.output.frames(stream).isEmpty())
        assertEquals(VoiceCategory.SPECTATE, admin.output.frames(stream).first().params.category)
        assertEquals("Radio", farRadio.client.roster.categories[radio.id]?.displayName)
    }

    @Test
    fun `positional stream is heard around its pose only`() {
        val sim = sim()
        val api = EngineVoxApi(sim.server, "test")
        val near = sim.join("Near", pose(3.5))
        val far = sim.join("Far", pose(30.5))
        sim.connectAll()
        val phone = api.registerCategory("phone", "Phone")
        val stream = api.createStream("phone:speaker", phone)
        sim.step(2)

        val next = tone(sim)
        repeat(30) { api.sendFrame(stream, next(), pose(0.5), maxDistance = 8.0); sim.step() }

        val heard = near.output.frames(stream)
        assertTrue(heard.size > 20, "heard ${heard.size}")
        assertTrue(heard.first().params.positional)
        assertEquals(phone, heard.first().params.category)
        assertTrue(far.output.frames(stream).isEmpty())
    }
}
