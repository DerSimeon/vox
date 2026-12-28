package lol.simeon.vox.server

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.GroupId
import lol.simeon.vox.api.Identity
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoxEvent
import lol.simeon.vox.api.VoxPermissions
import lol.simeon.vox.core.groups.GroupManager
import lol.simeon.vox.core.protocol.ChannelInfo
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.protocol.NoticeLevel
import lol.simeon.vox.core.protocol.Protocol

/** Handles reliable control messages and keeps every connected client's roster/group view in sync. */
internal class ControlHandler(private val server: VoiceServer) {
    private val participants get() = server.participants
    private val groups get() = server.groups

    fun handle(id: ParticipantId, message: ControlMessage) {
        if (participants[id] == null) return
        when (message) {
            is ControlMessage.ClientHello -> onClientHello(id, message)
            is ControlMessage.GroupCreate -> onGroupCreate(id, message)
            is ControlMessage.GroupJoin -> onGroupJoin(id, message)
            ControlMessage.GroupLeave -> onGroupLeave(id)
            is ControlMessage.ChannelJoin -> onChannelJoin(id, message.channel)
            is ControlMessage.ChannelLeave -> onChannelLeave(id, message.channel)
            is ControlMessage.ChannelSelect -> onChannelSelect(id, message.channel)
            is ControlMessage.SetLocalVolume -> server.volumes[id, message.speaker] = message.gain
            is ControlMessage.CallStart -> server.calls.start(id, message.target)
            ControlMessage.CallAccept -> server.calls.accept(id)
            ControlMessage.CallEnd -> server.calls.end(id)
            is ControlMessage.CallAvatar -> server.calls.relayAvatar(id, message)
            is ControlMessage.WebSpectate -> onWebSpectate(id, message)
            is ControlMessage.WebVirtualPosition -> onWebVirtualPosition(id, message)
            is ControlMessage.WebBroadcast -> onWebBroadcast(id, message.enabled)
            // server -> client messages are ignored if a client echoes them
            is ControlMessage.ServerInfo, is ControlMessage.ParticipantInfo, is ControlMessage.ParticipantRemoved,
            is ControlMessage.GroupState, is ControlMessage.GroupRemoved, is ControlMessage.SelfState,
            is ControlMessage.ChannelList, is ControlMessage.CategoryList, is ControlMessage.CallState,
            is ControlMessage.Notice, is ControlMessage.Disconnect -> Unit
        }
    }

    private fun onClientHello(id: ParticipantId, hello: ControlMessage.ClientHello) {
        if (hello.protocolVersion != Protocol.VERSION.toInt()) {
            val reason = "Incompatible voice protocol ${hello.protocolVersion}, server has ${Protocol.VERSION}"
            server.sendControl(id, ControlMessage.Disconnect(reason))
            return
        }
        server.calls.end(id) // a client that starts over has forgotten its call
        val info = server.openSession(id)
        server.sendControl(id, info)
        // Full state for the newcomer.
        for (p in participants.snapshot.values) if (p.id != id) server.sendControl(id, participantInfo(p.id) ?: continue)
        for (g in groups.allGroups) server.sendControl(id, groupState(g.id) ?: continue)
        server.sendControl(id, channelList(id))
        server.sendControl(id, server.categoryList())
        autoJoinChannels(id)
        sendSelfState(id)
    }

    // ---- groups --------------------------------------------------------------------------------------------------

    private fun onGroupCreate(id: ParticipantId, m: ControlMessage.GroupCreate) {
        if (!server.config.routing.groupsEnabled) return notice(id, NoticeLevel.ERROR, "Groups are disabled on this server")
        if (!server.hasPermission(id, VoxPermissions.GROUP_CREATE)) return notice(id, NoticeLevel.ERROR, "You may not create groups")
        if (m.name.isBlank()) return notice(id, NoticeLevel.ERROR, "Group name must not be empty")
        val previous = groups.groupOf(id)?.id
        val group = groups.create(id, m.name, m.password, m.isolated)
        participants.update(id) { it.copy(group = group.id) }
        server.backend.onEvent(VoxEvent.GroupCreated(group.id, id, group.name))
        previous?.let { broadcastGroup(it) }
        broadcastGroup(group.id)
        broadcastParticipant(id)
        sendSelfState(id)
    }

    private fun onGroupJoin(id: ParticipantId, m: ControlMessage.GroupJoin) {
        if (!server.hasPermission(id, VoxPermissions.GROUP_JOIN)) return notice(id, NoticeLevel.ERROR, "You may not join groups")
        val previous = groups.groupOf(id)?.id
        when (groups.join(id, m.group, m.password)) {
            GroupManager.JoinResult.NoSuchGroup -> return notice(id, NoticeLevel.ERROR, "That group no longer exists")
            GroupManager.JoinResult.WrongPassword -> return notice(id, NoticeLevel.ERROR, "Wrong group password")
            GroupManager.JoinResult.Joined -> Unit
        }
        participants.update(id) { it.copy(group = m.group) }
        server.backend.onEvent(VoxEvent.GroupMemberChanged(m.group, id, joined = true))
        if (previous != null && previous != m.group) broadcastGroup(previous)
        broadcastGroup(m.group)
        broadcastParticipant(id)
        sendSelfState(id)
    }

    private fun onGroupLeave(id: ParticipantId) {
        val group = groups.leave(id) ?: return
        participants.update(id) { it.copy(group = null) }
        server.backend.onEvent(VoxEvent.GroupMemberChanged(group.id, id, joined = false))
        broadcastGroup(group.id)
        broadcastParticipant(id)
        sendSelfState(id)
    }

    // ---- channels ------------------------------------------------------------------------------------------------

    private fun canJoinChannel(id: ParticipantId, channel: ChannelId): Boolean {
        val permission = groups.channel(channel)?.permission ?: return groups.channel(channel) != null
        return server.hasPermission(id, permission)
    }

    private fun onChannelJoin(id: ParticipantId, channel: ChannelId) {
        if (!canJoinChannel(id, channel)) return notice(id, NoticeLevel.ERROR, "You may not join channel ${channel.value}")
        groups.joinChannel(id, channel)
        participants.update(id) { it.copy(channels = it.channels + channel) }
        sendSelfState(id)
    }

    private fun onChannelLeave(id: ParticipantId, channel: ChannelId) {
        groups.leaveChannel(id, channel)
        participants.update(id) {
            it.copy(channels = it.channels - channel, activeChannel = it.activeChannel?.takeIf { c -> c != channel })
        }
        sendSelfState(id)
    }

    private fun onChannelSelect(id: ParticipantId, channel: ChannelId?) {
        participants.update(id) { it.copy(activeChannel = channel?.takeIf { c -> c in it.channels }) }
    }

    private fun autoJoinChannels(id: ParticipantId) {
        for (def in groups.channels) {
            if (def.autoJoin && canJoinChannel(id, def.id)) {
                groups.joinChannel(id, def.id)
                participants.update(id) { it.copy(channels = it.channels + def.id) }
            }
        }
    }

    // ---- web -----------------------------------------------------------------------------------------------------

    private fun onWebSpectate(id: ParticipantId, m: ControlMessage.WebSpectate) {
        if (!server.hasPermission(id, VoxPermissions.ADMIN_SPECTATE)) return notice(id, NoticeLevel.ERROR, "No spectate permission")
        val target = m.target?.let { server.participant(it) }
        if (m.target != null && target == null) return notice(id, NoticeLevel.ERROR, "Player is not connected")
        participants.update(id) { it.copy(spectating = target, virtualPose = if (target != null) null else it.virtualPose) }
        val text = if (target != null) "Spectating ${participants[target]?.identity?.displayName}" else "Stopped spectating"
        notice(id, NoticeLevel.INFO, text)
    }

    private fun onWebVirtualPosition(id: ParticipantId, m: ControlMessage.WebVirtualPosition) {
        if (participants[id]?.identity !is Identity.WebUser) return
        participants.update(id) { it.copy(virtualPose = Pose(m.world, m.x, m.y, m.z), spectating = null) }
    }

    private fun onWebBroadcast(id: ParticipantId, enabled: Boolean) {
        if (enabled && !server.hasPermission(id, VoxPermissions.GLOBAL_TALK)) {
            return notice(id, NoticeLevel.ERROR, "No broadcast permission")
        }
        participants.update(id) { it.copy(broadcast = enabled) }
        sendSelfState(id)
    }

    // ---- outgoing ------------------------------------------------------------------------------------------------

    fun notice(id: ParticipantId, level: NoticeLevel, text: String) = server.sendControl(id, ControlMessage.Notice(level, text))

    /** Sends [message] to every participant that has a voice session. */
    fun broadcast(message: ControlMessage) {
        for (id in server.connectedParticipants()) server.sendControl(id, message)
    }

    fun broadcastParticipant(id: ParticipantId) {
        val info = participantInfo(id) ?: return
        for (other in server.connectedParticipants()) if (other != id) server.sendControl(other, info)
    }

    fun broadcastGroup(group: GroupId) {
        broadcast(groupState(group) ?: ControlMessage.GroupRemoved(group))
    }

    fun sendSelfState(id: ParticipantId) {
        val s = participants[id] ?: return
        server.sendControl(
            id,
            ControlMessage.SelfState(
                group = s.group,
                channels = s.channels,
                muted = s.muted,
                canTalk = server.hasPermission(id, VoxPermissions.TALK),
                canWhisper = server.hasPermission(id, VoxPermissions.WHISPER),
                canCreateGroups = server.config.routing.groupsEnabled && server.hasPermission(id, VoxPermissions.GROUP_CREATE),
                isAdmin = server.hasPermission(id, VoxPermissions.ADMIN),
            ),
        )
    }

    private fun participantInfo(id: ParticipantId): ControlMessage.ParticipantInfo? {
        val s = participants[id] ?: return null
        return ControlMessage.ParticipantInfo(
            participant = id,
            player = (s.identity as? Identity.Player)?.uuid,
            name = s.identity.displayName,
            muted = s.muted,
            group = s.group,
        )
    }

    private fun groupState(id: GroupId): ControlMessage.GroupState? {
        val g = groups.group(id) ?: return null
        return ControlMessage.GroupState(g.id, g.name, g.owner, g.isolated, g.hasPassword, g.members.toList())
    }

    private fun channelList(id: ParticipantId) = ControlMessage.ChannelList(
        groups.channels.map { ChannelInfo(it.id, it.displayName, positional = false, joinable = canJoinChannel(id, it.id)) },
    )
}
