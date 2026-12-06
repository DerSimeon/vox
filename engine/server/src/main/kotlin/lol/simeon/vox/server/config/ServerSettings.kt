package lol.simeon.vox.server.config

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.core.audio.GainCurve
import lol.simeon.vox.core.groups.ChannelDefinition
import lol.simeon.vox.core.occlusion.MaterialTable
import lol.simeon.vox.core.occlusion.OcclusionConfig
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.core.routing.RoutingConfig
import lol.simeon.vox.server.VoiceServerConfig
import lol.simeon.vox.server.web.WebBridgeConfig

/** Platform-independent server settings shared by the mods and the Paper plugin; persisted by [ServerSettingsJson]. */
data class ServerSettings(
    /** UDP port for voice. 0 = same as the Minecraft server port (works for most hosts). */
    val port: Int = Protocol.DEFAULT_UDP_PORT,
    val bindAddress: String = "0.0.0.0",
    /** Host advertised to clients. Empty = the address the client used to connect to the game. */
    val advertisedHost: String = "",
    val maxDistance: Double = 48.0,
    val whisperDistance: Double = 12.0,
    /** linear, inverse or exponential */
    val gainCurve: String = "inverse",
    val groupsEnabled: Boolean = true,
    val groupProximity: Boolean = true,
    val occlusion: Occlusion = Occlusion(),
    val channels: List<Channel> = emptyList(),
    /** Allow clients to show who is speaking (false for roleplay servers). */
    val showSpeakers: Boolean = true,
    /** Players with vanilla permission level >= this are Vox admins (mute, spectate, occlusion editing). */
    val adminPermissionLevel: Int = 2,
    val keepaliveMs: Int = Protocol.DEFAULT_KEEPALIVE_MS,
    val timeoutMs: Int = Protocol.DEFAULT_TIMEOUT_MS,
    /** Browser bridge (`/vox web`). Off by default; needs the WebRTC natives download on first enable. */
    val web: WebBridgeConfig = WebBridgeConfig(),
) {
    data class Occlusion(
        val enabled: Boolean = true,
        val strength: Float = 1.2f,
        val minGain: Float = 0.0f,
        val cacheTtlMs: Long = 150,
        /** Dampening for solid blocks that are not listed in [materials]. */
        val solidDefault: Float = 0.6f,
        val materials: Map<String, Float> = MaterialTable.DEFAULTS,
        /** How often (ticks) a cached chunk is re-sampled even without block events. */
        val chunkRefreshTicks: Int = 100,
        /** Vertical half-height (blocks) sampled around player eye level. */
        val sampleHalfHeight: Int = 24,
    )

    data class Channel(
        val id: String,
        val displayName: String = id,
        val permission: String? = null,
        val autoJoin: Boolean = false,
    )

    fun toEngine(version: String): VoiceServerConfig = VoiceServerConfig(
        bindAddress = bindAddress,
        port = port,
        keepaliveMs = keepaliveMs,
        timeoutMs = timeoutMs,
        routing = RoutingConfig(
            maxDistance = maxDistance,
            whisperDistance = whisperDistance,
            gainCurve = GainCurve.byName(gainCurve),
            groupsEnabled = groupsEnabled,
            groupProximity = groupProximity,
        ),
        occlusion = OcclusionConfig(
            enabled = occlusion.enabled,
            strength = occlusion.strength,
            minGain = occlusion.minGain,
            cacheTtlMs = occlusion.cacheTtlMs,
        ),
        materials = MaterialTable(occlusion.materials, occlusion.solidDefault),
        channels = channels.map { ChannelDefinition(ChannelId(it.id), it.displayName, it.permission, it.autoJoin) },
        showSpeakers = showSpeakers,
        serverVersion = version,
    )
}
