package lol.simeon.vox.client

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.GroupId
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.core.protocol.CategoryInfo
import lol.simeon.vox.core.protocol.ChannelInfo
import lol.simeon.vox.core.protocol.ControlMessage
import java.util.concurrent.ConcurrentHashMap

/** The client's view of who is on the server, groups, channels and its own state. Fed by control messages. */
class ClientRoster {
    private val participantMap = ConcurrentHashMap<ParticipantId, ControlMessage.ParticipantInfo>()
    private val groupMap = ConcurrentHashMap<GroupId, ControlMessage.GroupState>()

    @Volatile
    var channels: List<ChannelInfo> = emptyList()
        private set

    /** Volume categories by id; the client shows one slider each, keyed by [CategoryInfo.name]. */
    @Volatile
    var categories: Map<Int, CategoryInfo> = emptyMap()
        private set

    @Volatile
    var self: ControlMessage.SelfState = ControlMessage.SelfState(
        group = null, channels = emptySet(), muted = false,
        canTalk = true, canWhisper = true, canCreateGroups = true, isAdmin = false,
    )
        private set

    /** Per-speaker local volume (0..2), applied on top of the server gain. */
    val localVolumes = ConcurrentHashMap<ParticipantId, Float>()

    val participants: Collection<ControlMessage.ParticipantInfo> get() = participantMap.values
    val groups: Collection<ControlMessage.GroupState> get() = groupMap.values

    fun participant(id: ParticipantId): ControlMessage.ParticipantInfo? = participantMap[id]
    fun group(id: GroupId): ControlMessage.GroupState? = groupMap[id]
    fun name(id: ParticipantId): String = participantMap[id]?.name ?: id.toString()
    fun myGroup(): ControlMessage.GroupState? = self.group?.let { groupMap[it] }
    fun inChannel(channel: ChannelId): Boolean = channel in self.channels

    /** @return true if the message was a roster update. */
    fun apply(message: ControlMessage): Boolean {
        when (message) {
            is ControlMessage.ParticipantInfo -> participantMap[message.participant] = message
            is ControlMessage.ParticipantRemoved -> participantMap.remove(message.participant)
            is ControlMessage.GroupState -> groupMap[message.group] = message
            is ControlMessage.GroupRemoved -> groupMap.remove(message.group)
            is ControlMessage.SelfState -> self = message
            is ControlMessage.ChannelList -> channels = message.channels
            is ControlMessage.CategoryList -> categories = message.categories.associateBy { it.id }
            else -> return false
        }
        return true
    }

    fun clear() {
        participantMap.clear()
        groupMap.clear()
        channels = emptyList()
        categories = emptyMap()
    }
}
