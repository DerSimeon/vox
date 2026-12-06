package lol.simeon.vox.codec.opus4j

import de.maxhenkel.opus4j.OpusEncoder.Application
import lol.simeon.vox.core.audio.OpusCodecFactory
import lol.simeon.vox.core.audio.OpusDecoder
import lol.simeon.vox.core.audio.OpusEncoder
import lol.simeon.vox.core.audio.OpusEncoderConfig
import lol.simeon.vox.core.protocol.Protocol

/** Native libopus through opus4j (JNI). Preferred when the platform natives load. */
class Opus4jCodecFactory : OpusCodecFactory {
    override val name = "opus4j"
    override val priority = 100

    override val available: Boolean by lazy {
        runCatching {
            de.maxhenkel.opus4j.OpusDecoder(Protocol.SAMPLE_RATE, Protocol.CHANNELS).close()
        }.isSuccess
    }

    override fun createEncoder(config: OpusEncoderConfig): OpusEncoder {
        val app = when (config.application) {
            OpusEncoderConfig.Application.VOIP -> Application.VOIP
            OpusEncoderConfig.Application.AUDIO -> Application.AUDIO
            OpusEncoderConfig.Application.LOW_DELAY -> Application.LOW_DELAY
        }
        return Opus4jEncoder(de.maxhenkel.opus4j.OpusEncoder(Protocol.SAMPLE_RATE, Protocol.CHANNELS, app).apply {
            setMaxPayloadSize(Protocol.MAX_OPUS_FRAME)
            if (config.fec) setMaxPacketLossPercentage(config.expectedLossPercent / 100f)
        })
    }

    override fun createDecoder(): OpusDecoder {
        val decoder = de.maxhenkel.opus4j.OpusDecoder(Protocol.SAMPLE_RATE, Protocol.CHANNELS)
        decoder.setFrameSize(Protocol.FRAME_SAMPLES)
        return Opus4jDecoder(decoder)
    }
}
