package lol.simeon.vox.mod.config

import lol.simeon.vox.client.TalkMode
import lol.simeon.vox.client.VoiceClientConfig
import lol.simeon.vox.core.audio.OpusEncoderConfig

/** Client-side settings, persisted as JSON. */
data class VoxClientConfig(
    val talkMode: TalkMode = TalkMode.PUSH_TO_TALK,
    val vadOpenDb: Float = -40f,
    val vadCloseDb: Float = -45f,
    val microphoneGain: Float = 1f,
    val outputGain: Float = 1f,
    /** Empty = system default device. */
    val microphoneDevice: String = "",
    val outputDevice: String = "",
    val bitrate: Int = 32_000,
    val showHud: Boolean = true,
    /** Animated "VOX" watermark + own voice status, top left. */
    val showWatermark: Boolean = true,
    /** List who is currently speaking (only if the server allows it too). */
    val showSpeakers: Boolean = true,
    val hudX: Int = 4,
    val hudY: Int = 4,
    val localVolumes: Map<String, Float> = emptyMap(),
    /** Volume per voice category name ("proximity", or a server's own such as "radio"). */
    val categoryVolumes: Map<String, Float> = emptyMap(),
) {
    fun toEngine(version: String): VoiceClientConfig = VoiceClientConfig(
        talkMode = talkMode,
        vadOpenDb = vadOpenDb,
        vadCloseDb = vadCloseDb,
        microphoneGain = microphoneGain,
        outputGain = outputGain,
        categoryVolumes = categoryVolumes,
        encoder = OpusEncoderConfig(bitrate = bitrate),
        clientVersion = version,
    )
}
