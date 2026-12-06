package lol.simeon.vox.core.groups

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.GroupId
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.core.routing.GroupView
import java.security.MessageDigest

/**
 * Owns groups and channel membership. All mutation happens on the voice thread; reads may happen from
 * anywhere and see a consistent (possibly slightly stale) view.
 */
class GroupManager(channels: List<ChannelDefinition> = emptyList()) : GroupView {
    sealed interface JoinResult {
        data object Joined : JoinResult
        data object NoSuchGroup : JoinResult
        data object WrongPassword : JoinResult
    }

    @Volatile
    private var groups: Map<GroupId, Group> = emptyMap()

    @Volatile
    private var channelDefs: Map<ChannelId, ChannelDefinition> = channels.associateBy { it.id }

    @Volatile
    private var channelMembers: Map<ChannelId, Set<ParticipantId>> = emptyMap()

    private var nextGroupId = 1

    val allGroups: Collection<Group> get() = groups.values
    val channels: Collection<ChannelDefinition> get() = channelDefs.values

    fun group(id: GroupId): Group? = groups[id]
    fun channel(id: ChannelId): ChannelDefinition? = channelDefs[id]

    fun groupOf(participant: ParticipantId): Group? = groups.values.firstOrNull { participant in it.members }

    fun channelsOf(participant: ParticipantId): Set<ChannelId> =
        channelMembers.filterValues { participant in it }.keys

    // ---- GroupView ---------------------------------------------------------------------------------

    override fun groupMembers(group: GroupId): Collection<ParticipantId> = groups[group]?.members ?: emptySet()
    override fun isIsolated(group: GroupId): Boolean = groups[group]?.isolated ?: false
    override fun channelMembers(channel: ChannelId): Collection<ParticipantId> = channelMembers[channel] ?: emptySet()

    // ---- groups ------------------------------------------------------------------------------------

    fun create(owner: ParticipantId, name: String, password: String?, isolated: Boolean): Group {
        leave(owner)
        val id = GroupId(nextGroupId++)
        val passwordHash = password?.takeIf { it.isNotEmpty() }?.let { hash(id, it) }
        val group = Group(id, name.trim().take(MAX_NAME), owner, isolated, passwordHash, setOf(owner))
        groups = groups + (id to group)
        return group
    }

    fun join(participant: ParticipantId, id: GroupId, password: String?): JoinResult {
        val group = groups[id] ?: return JoinResult.NoSuchGroup
        if (group.passwordHash != null && (password == null || !hash(id, password).contentEquals(group.passwordHash))) {
            return JoinResult.WrongPassword
        }
        if (participant in group.members) return JoinResult.Joined
        leave(participant)
        groups = groups + (id to group.copy(members = group.members + participant))
        return JoinResult.Joined
    }

    /** @return the group that was left, or null. Empty groups are disbanded; ownership passes to the next member. */
    fun leave(participant: ParticipantId): Group? {
        val group = groupOf(participant) ?: return null
        val remaining = group.members - participant
        groups = if (remaining.isEmpty()) {
            groups - group.id
        } else {
            val owner = if (group.owner == participant) remaining.first() else group.owner
            groups + (group.id to group.copy(members = remaining, owner = owner))
        }
        return group
    }

    fun disband(id: GroupId): Group? {
        val group = groups[id] ?: return null
        groups = groups - id
        return group
    }

    // ---- channels ----------------------------------------------------------------------------------

    fun setChannels(defs: List<ChannelDefinition>) {
        channelDefs = defs.associateBy { it.id }
        channelMembers = channelMembers.filterKeys { it in channelDefs }
    }

    fun joinChannel(participant: ParticipantId, id: ChannelId): Boolean {
        if (id !in channelDefs) return false
        channelMembers = channelMembers + (id to (channelMembers[id].orEmpty() + participant))
        return true
    }

    fun leaveChannel(participant: ParticipantId, id: ChannelId) {
        val members = channelMembers[id] ?: return
        channelMembers = channelMembers + (id to (members - participant))
    }

    /** Removes a participant from everything (disconnect). @return the group they were in, if any. */
    fun forget(participant: ParticipantId): Group? {
        channelMembers = channelMembers.mapValues { it.value - participant }
        return leave(participant)
    }

    private fun hash(id: GroupId, password: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update("vox-group-${id.value}:".toByteArray())
        return md.digest(password.toByteArray())
    }

    private companion object {
        const val MAX_NAME = 32
    }
}
