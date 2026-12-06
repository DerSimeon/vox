package lol.simeon.vox.server.web

import java.util.UUID

/** What a redeemed web token entitles a browser session to. Permissions are snapshotted at issue time. */
data class WebGrant(
    val linkedPlayer: UUID?,
    val displayName: String,
    val permissions: Set<String>,
    val issuedAt: Long,
)
