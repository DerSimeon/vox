package lol.simeon.vox.core.audio

/** Implementations are discovered via [java.util.ServiceLoader]; highest [priority] wins. */
interface OpusCodecFactory {
    val name: String

    /** Higher = preferred. Native implementations should use 100, pure-JVM ones 10. */
    val priority: Int

    /** False if e.g. natives failed to load on this platform. */
    val available: Boolean

    fun createEncoder(config: OpusEncoderConfig = OpusEncoderConfig()): OpusEncoder
    fun createDecoder(): OpusDecoder
}
