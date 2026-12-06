package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.GroupId
import lol.simeon.vox.api.ParticipantId

/** Read-only view of group/channel membership the router needs. */
interface GroupView {
    fun groupMembers(group: GroupId): Collection<ParticipantId>
    fun isIsolated(group: GroupId): Boolean
    fun channelMembers(channel: ChannelId): Collection<ParticipantId>
}
