package lol.simeon.vox.client

import lol.simeon.vox.core.audio.OpusEncoderConfig

data class VoiceClientConfig(
    val talkMode: TalkMode = TalkMode.PUSH_TO_TALK,
    val vadOpenDb: Float = -40f,
    val vadCloseDb: Float = -45f,
    val vadHangoverFrames: Int = 15,
    /** Multiplier applied to captured samples before encoding. */
    val microphoneGain: Float = 1f,
    /** Master multiplier for everything played back. */
    val outputGain: Float = 1f,
    /** Volume per category name (e.g. "proximity", or an addon's "radio"); missing = 1. */
    val categoryVolumes: Map<String, Float> = emptyMap(),
    val encoder: OpusEncoderConfig = OpusEncoderConfig(),
    val jitterMinDepth: Int = 2,
    val jitterMaxDepth: Int = 10,
    val jitterInitialDepth: Int = 3,
    val helloIntervalMs: Long = 500,
    val helloAttempts: Int = 20,
    val pingIntervalMs: Long = 2_000,
    val clientVersion: String = "dev",
)
