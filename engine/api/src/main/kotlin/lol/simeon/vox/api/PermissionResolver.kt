package lol.simeon.vox.api

fun interface PermissionResolver {
    fun has(participant: ParticipantId, permission: String): Boolean

    companion object {
        val ALLOW_ALL = PermissionResolver { _, _ -> true }
        val DENY_ALL = PermissionResolver { _, _ -> false }
    }
}
