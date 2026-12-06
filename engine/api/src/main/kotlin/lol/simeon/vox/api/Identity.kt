package lol.simeon.vox.api

import java.util.UUID

/** Who a participant is. Players are identified by their Minecraft UUID; web users by a server-issued name. */
sealed interface Identity {
    val displayName: String

    data class Player(val uuid: UUID, override val displayName: String) : Identity

    /** Browser session. [linkedPlayer] is the player that issued the web token (for permissions). */
    data class WebUser(val sessionName: String, val linkedPlayer: UUID?) : Identity {
        override val displayName: String get() = sessionName
    }

    /** Addon-provided audio source (radio, jukebox, ...). */
    data class Source(override val displayName: String) : Identity
}
