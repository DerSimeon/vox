package lol.simeon.vox.core.protocol

/** Wire-level constants shared by every transport (UDP and WebRTC DataChannel). */
object Protocol {
    /** "VX" */
    const val MAGIC: Short = 0x5658
    const val VERSION: Byte = 1

    const val SAMPLE_RATE = 48_000
    const val FRAME_MS = 20
    const val FRAME_SAMPLES = SAMPLE_RATE / 1000 * FRAME_MS // 960
    const val CHANNELS = 1

    /** Header: magic(2) version(1) type(1) sessionId(4) seq(4) */
    const val HEADER_SIZE = 12
    const val GCM_TAG_BYTES = 16
    const val GCM_NONCE_BYTES = 12
    const val SESSION_KEY_BYTES = 16

    /** Keep well under common MTU; Opus frames at 64 kbps are ~160 B. */
    const val MAX_PACKET_SIZE = 1200
    const val MAX_OPUS_FRAME = 1024

    const val DEFAULT_UDP_PORT = 24_454
    const val DEFAULT_KEEPALIVE_MS = 1_000
    const val DEFAULT_TIMEOUT_MS = 10_000
}
