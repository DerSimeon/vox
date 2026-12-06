package lol.simeon.vox.server

import lol.simeon.vox.core.groups.ChannelDefinition
import lol.simeon.vox.core.occlusion.MaterialTable
import lol.simeon.vox.core.occlusion.OcclusionConfig
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.core.routing.RoutingConfig

data class VoiceServerConfig(
    val bindAddress: String = "0.0.0.0",
    val port: Int = Protocol.DEFAULT_UDP_PORT,
    val keepaliveMs: Int = Protocol.DEFAULT_KEEPALIVE_MS,
    val timeoutMs: Int = Protocol.DEFAULT_TIMEOUT_MS,
    /** No voice frames for this long = speaker considered silent (TalkStopped event). */
    val talkStopMs: Long = 300,
    val routing: RoutingConfig = RoutingConfig(),
    val occlusion: OcclusionConfig = OcclusionConfig(),
    val materials: MaterialTable = MaterialTable(),
    val channels: List<ChannelDefinition> = emptyList(),
    /** Let clients display who is speaking. */
    val showSpeakers: Boolean = true,
    val serverVersion: String = "dev",
)
