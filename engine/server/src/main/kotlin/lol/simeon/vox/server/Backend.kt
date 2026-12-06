package lol.simeon.vox.server

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.PermissionResolver
import lol.simeon.vox.api.VoxEvent
import lol.simeon.vox.core.occlusion.BlockSampler
import lol.simeon.vox.core.protocol.ControlMessage

/**
 * What the hosting platform (Fabric/NeoForge server mod, Paper plugin, standalone bridge) provides to the
 * voice server. Every method may be called from the voice thread; implementations must be thread-safe and
 * must not block on the game thread.
 */
interface Backend {
    /** Deliver a reliable control message to a participant (custom payload, plugin message, WebSocket). */
    fun sendControl(participant: ParticipantId, message: ControlMessage)

    val permissions: PermissionResolver

    /** Null disables occlusion. */
    val blockSampler: BlockSampler?
        get() = null

    /** Engine events, to be re-published on the platform event bus. Called on the voice thread. */
    fun onEvent(event: VoxEvent) = Unit

    /** Host to advertise to clients for the UDP endpoint; empty = same host as the game connection. */
    val advertisedHost: String
        get() = ""
}
