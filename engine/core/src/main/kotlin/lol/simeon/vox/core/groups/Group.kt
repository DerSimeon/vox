package lol.simeon.vox.core.groups

import lol.simeon.vox.api.GroupId
import lol.simeon.vox.api.ParticipantId

/** Ad-hoc player group. [passwordHash] is a salted SHA-256 so plaintext never sits in memory. */
data class Group(
    val id: GroupId,
    val name: String,
    val owner: ParticipantId?,
    /** Members hear only each other, no proximity. */
    val isolated: Boolean,
    val passwordHash: ByteArray?,
    val members: Set<ParticipantId>,
) {
    val hasPassword: Boolean get() = passwordHash != null

    override fun equals(other: Any?) = other is Group && other.id == id
    override fun hashCode() = id.hashCode()
}
