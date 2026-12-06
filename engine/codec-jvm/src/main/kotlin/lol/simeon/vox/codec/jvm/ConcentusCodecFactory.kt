package lol.simeon.vox.codec.jvm

import lol.simeon.vox.core.audio.OpusCodecFactory
import lol.simeon.vox.core.audio.OpusDecoder
import lol.simeon.vox.core.audio.OpusEncoder
import lol.simeon.vox.core.audio.OpusEncoderConfig

/** Pure-Java Opus via Concentus. Slow-ish but runs everywhere; used for tests and as a fallback. */
class ConcentusCodecFactory : OpusCodecFactory {
    override val name = "concentus"
    override val priority = 10
    override val available = true

    override fun createEncoder(config: OpusEncoderConfig): OpusEncoder = ConcentusEncoder(config)
    override fun createDecoder(): OpusDecoder = ConcentusDecoder()
}
