package lol.simeon.vox.server

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.client.AudioCapture
import lol.simeon.vox.client.AudioOutput
import lol.simeon.vox.client.ClientTransport
import lol.simeon.vox.client.SpatialParams
import lol.simeon.vox.client.VoiceClient
import lol.simeon.vox.client.VoiceClientConfig
import lol.simeon.vox.codec.jvm.ConcentusCodecFactory
import lol.simeon.vox.core.protocol.Protocol
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals

class ClientCloseTest {
    private val closed = CopyOnWriteArrayList<String>()

    private fun closing(name: String) { closed += "$name on ${Thread.currentThread().name}" }

    private inner class Output : AudioOutput {
        override fun play(speaker: ParticipantId, pcm: ShortArray, params: SpatialParams) = Unit
        override fun stop(speaker: ParticipantId) = Unit
        override fun close() = closing("output")
    }

    private inner class Microphone(val name: String) : AudioCapture {
        override val sampleRate = Protocol.SAMPLE_RATE
        override fun start() = Unit
        override fun stop() = Unit
        override fun read(buffer: ShortArray) = 0
        override fun close() = closing(name)
    }

    @Test
    fun `devices are released on the audio thread and later calls are harmless`() {
        val client = VoiceClient(
            config = VoiceClientConfig(),
            codec = ConcentusCodecFactory(),
            output = Output(),
            control = { },
            transportFactory = ClientTransport.Factory { _, _, _ -> error("never connects") },
        )
        client.setCapture(Microphone("old mic"))
        client.setCapture(Microphone("new mic"))
        client.start()
        client.close()
        // Minecraft leaves the world after it announced that it is stopping.
        client.disconnect("left server")

        val thread = "vox-client-audio"
        assertEquals(listOf("old mic on $thread", "new mic on $thread", "output on $thread"), closed.toList())
    }
}
