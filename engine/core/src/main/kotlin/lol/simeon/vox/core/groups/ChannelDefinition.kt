package lol.simeon.vox.core.groups

import lol.simeon.vox.api.ChannelId

/** Admin-defined persistent channel (from config). */
data class ChannelDefinition(
    val id: ChannelId,
    val displayName: String,
    /** Permission required to join; null = everyone. */
    val permission: String? = null,
    /** Auto-join for everyone who has permission. */
    val autoJoin: Boolean = false,
)
