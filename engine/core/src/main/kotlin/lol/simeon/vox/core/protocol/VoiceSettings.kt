package lol.simeon.vox.core.protocol

/** Server settings the client needs to know, pushed in [ControlMessage.ServerInfo]. */
data class VoiceSettings(
    val maxDistance: Float,
    val whisperDistance: Float,
    val keepaliveMs: Int,
    val timeoutMs: Int,
    val groupsEnabled: Boolean,
    val occlusionEnabled: Boolean,
    /** Server allows clients to show who is currently speaking (RP servers may hide it). */
    val showSpeakers: Boolean = true,
)
