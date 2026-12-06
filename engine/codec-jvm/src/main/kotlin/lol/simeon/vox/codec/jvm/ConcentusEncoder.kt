package lol.simeon.vox.codec.jvm

import lol.simeon.vox.core.audio.OpusEncoder
import lol.simeon.vox.core.audio.OpusEncoderConfig
import lol.simeon.vox.core.protocol.Protocol
import io.github.jaredmdobson.concentus.OpusApplication

internal class ConcentusEncoder(config: OpusEncoderConfig) : OpusEncoder {
    private val encoder = io.github.jaredmdobson.concentus.OpusEncoder(
        Protocol.SAMPLE_RATE,
        Protocol.CHANNELS,
        when (config.application) {
            OpusEncoderConfig.Application.VOIP -> OpusApplication.OPUS_APPLICATION_VOIP
            OpusEncoderConfig.Application.AUDIO -> OpusApplication.OPUS_APPLICATION_AUDIO
            OpusEncoderConfig.Application.LOW_DELAY -> OpusApplication.OPUS_APPLICATION_RESTRICTED_LOWDELAY
        },
    ).apply {
        bitrate = config.bitrate
        complexity = config.complexity
        useInbandFEC = config.fec
        packetLossPercent = config.expectedLossPercent
    }

    override fun encode(pcm: ShortArray, out: ByteArray): Int =
        encoder.encode(pcm, 0, Protocol.FRAME_SAMPLES, out, 0, out.size)

    override fun setBitrate(bitrate: Int) {
        encoder.bitrate = bitrate
    }

    override fun close() = Unit
}
