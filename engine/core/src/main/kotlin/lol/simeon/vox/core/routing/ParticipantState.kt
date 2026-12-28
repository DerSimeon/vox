package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.GroupId
import lol.simeon.vox.api.Identity
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoiceCategory

/**
 * Immutable per-participant routing state. Owned by the voice thread; changed by copying.
 * Positions live in [WorldSnapshot], not here, because they change every tick.
 */
data class ParticipantState(
    val id: ParticipantId,
    val identity: Identity,
    /** Server-side mute: cannot be heard by anyone. */
    val muted: Boolean = false,
    /** Hears nothing. */
    val deafened: Boolean = false,
    val group: GroupId? = null,
    val channels: Set<ChannelId> = emptySet(),
    /** Channel that receives voice when the CHANNEL flag is set on a frame. */
    val activeChannel: ChannelId? = null,
    /** In a 1:1 call with this participant: they hear this speaker, nobody nearby does. */
    val callPeer: ParticipantId? = null,
    /** Web/admin: listen through this participant's ears. */
    val spectating: ParticipantId? = null,
    /** Web/admin: everything said goes to everyone (GLOBAL). */
    val broadcast: Boolean = false,
    /** Position for participants that have no game entity (web virtual position, audio sources). */
    val virtualPose: Pose? = null,
    /** Multiplier on occlusion strength for this speaker; 0 = never occluded. */
    val occlusionScale: Float = 1f,
    /** Speaker-specific hearing range override. */
    val maxDistance: Double? = null,
    /** Category this speaker's proximity voice is heard in (addon streams and sources); null = PROXIMITY. */
    val category: VoiceCategory? = null,
) {
    val isPlayer: Boolean get() = identity is Identity.Player
}
