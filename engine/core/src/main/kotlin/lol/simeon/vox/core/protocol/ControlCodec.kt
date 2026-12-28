package lol.simeon.vox.core.protocol

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.GroupId
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.core.protocol.ControlMessage.ServerInfo
import lol.simeon.vox.core.protocol.ControlMessage.ParticipantInfo
import lol.simeon.vox.core.protocol.ControlMessage.ParticipantRemoved
import lol.simeon.vox.core.protocol.ControlMessage.GroupState
import lol.simeon.vox.core.protocol.ControlMessage.GroupRemoved
import lol.simeon.vox.core.protocol.ControlMessage.SelfState
import lol.simeon.vox.core.protocol.ControlMessage.ChannelList
import lol.simeon.vox.core.protocol.ControlMessage.CategoryList
import lol.simeon.vox.core.protocol.ControlMessage.Notice
import lol.simeon.vox.core.protocol.ControlMessage.Disconnect
import lol.simeon.vox.core.protocol.ControlMessage.ClientHello
import lol.simeon.vox.core.protocol.ControlMessage.GroupCreate
import lol.simeon.vox.core.protocol.ControlMessage.GroupJoin
import lol.simeon.vox.core.protocol.ControlMessage.GroupLeave
import lol.simeon.vox.core.protocol.ControlMessage.ChannelJoin
import lol.simeon.vox.core.protocol.ControlMessage.ChannelLeave
import lol.simeon.vox.core.protocol.ControlMessage.ChannelSelect
import lol.simeon.vox.core.protocol.ControlMessage.SetLocalVolume
import lol.simeon.vox.core.protocol.ControlMessage.CallState
import lol.simeon.vox.core.protocol.ControlMessage.CallAvatar
import lol.simeon.vox.core.protocol.ControlMessage.CallStart
import lol.simeon.vox.core.protocol.ControlMessage.CallAccept
import lol.simeon.vox.core.protocol.ControlMessage.CallEnd
import lol.simeon.vox.core.protocol.ControlMessage.WebSpectate
import lol.simeon.vox.core.protocol.ControlMessage.WebVirtualPosition
import lol.simeon.vox.core.protocol.ControlMessage.WebBroadcast
import java.nio.ByteBuffer
import java.util.UUID

/**
 * Binary encoding for [ControlMessage]. `id(u8)` followed by fields. Strings are `u16 length + UTF-8`,
 * lists are `u16 count + items`, optionals are `u8 present + value`.
 */
object ControlCodec {
    const val MAX_SIZE = 32 * 1024
    private const val MAX_AVATAR_ITEMS = 6
    private const val MAX_ITEM_ID = 256

    fun encode(m: ControlMessage): ByteArray {
        val b = ByteBuffer.allocate(MAX_SIZE)
        b.put(m.id.toByte())
        when (m) {
            is ServerInfo -> {
                b.putInt(m.sessionId)
                b.put(m.secret.size.toByte()).put(m.secret)
                b.putString(m.voiceHost).putShort(m.voicePort.toShort())
                b.putInt(m.participantId.value)
                with(m.settings) {
                    b.putFloat(maxDistance).putFloat(whisperDistance).putInt(keepaliveMs).putInt(timeoutMs)
                    b.putBool(groupsEnabled).putBool(occlusionEnabled).putBool(showSpeakers)
                }
                b.putString(m.serverVersion)
            }
            is ParticipantInfo -> {
                b.putInt(m.participant.value).putOptional(m.player) { putUuid(it) }
                b.putString(m.name).putBool(m.muted).putOptional(m.group) { putInt(it.value) }
            }
            is ParticipantRemoved -> b.putInt(m.participant.value)
            is GroupState -> {
                b.putInt(m.group.value).putString(m.name).putOptional(m.owner) { putInt(it.value) }
                b.putBool(m.isolated).putBool(m.hasPassword)
                b.putShort(m.members.size.toShort())
                m.members.forEach { b.putInt(it.value) }
            }
            is GroupRemoved -> b.putInt(m.group.value)
            is SelfState -> {
                b.putOptional(m.group) { putInt(it.value) }
                b.putShort(m.channels.size.toShort())
                m.channels.forEach { b.putString(it.value) }
                b.putBool(m.muted).putBool(m.canTalk).putBool(m.canWhisper).putBool(m.canCreateGroups).putBool(m.isAdmin)
            }
            is ChannelList -> {
                b.putShort(m.channels.size.toShort())
                m.channels.forEach { c ->
                    b.putString(c.channel.value).putString(c.displayName).putBool(c.positional).putBool(c.joinable)
                }
            }
            is CategoryList -> {
                b.putShort(m.categories.size.toShort())
                m.categories.forEach { c -> b.put(c.id.toByte()).putString(c.name).putString(c.displayName) }
            }
            is Notice -> b.put(m.level.id.toByte()).putString(m.text)
            is Disconnect -> b.putString(m.reason)
            is ClientHello -> b.putShort(m.protocolVersion.toShort()).putString(m.clientVersion)
            is GroupCreate -> b.putString(m.name).putOptional(m.password) { putString(it) }.putBool(m.isolated)
            is GroupJoin -> b.putInt(m.group.value).putOptional(m.password) { putString(it) }
            GroupLeave -> Unit
            is ChannelJoin -> b.putString(m.channel.value)
            is ChannelLeave -> b.putString(m.channel.value)
            is SetLocalVolume -> b.putInt(m.speaker.value).putFloat(m.gain)
            is ChannelSelect -> b.putOptional(m.channel) { putString(it.value) }
            is CallState -> b.put(m.phase.id.toByte()).putOptional(m.peer) { putInt(it.value) }
            is CallAvatar -> {
                b.putFloat(m.headYaw).putFloat(m.pitch).putFloat(m.walkSpeed).putBool(m.crouching)
                b.putInt(m.skyColor).putInt(m.fogColor)
                b.putShort(m.equipment.size.toShort())
                m.equipment.forEach { b.putString(it) }
            }
            is CallStart -> b.putInt(m.target.value)
            CallAccept, CallEnd -> Unit
            is WebSpectate -> b.putOptional(m.target) { putUuid(it) }
            is WebVirtualPosition -> b.putString(m.world).putDouble(m.x).putDouble(m.y).putDouble(m.z)
            is WebBroadcast -> b.putBool(m.enabled)
        }
        b.flip()
        return ByteArray(b.remaining()).also { b.get(it) }
    }

    /** @throws ProtocolException on unknown id or truncated data. */
    fun decode(data: ByteArray): ControlMessage = decode(ByteBuffer.wrap(data))

    fun decode(b: ByteBuffer): ControlMessage {
        try {
            return when (val id = b.get().toInt() and 0xFF) {
                1 -> ServerInfo(
                    sessionId = b.getInt(),
                    secret = ByteArray(b.get().toInt() and 0xFF).also { b.get(it) },
                    voiceHost = b.getString(),
                    voicePort = b.getShort().toInt() and 0xFFFF,
                    participantId = ParticipantId(b.getInt()),
                    settings = VoiceSettings(b.getFloat(), b.getFloat(), b.getInt(), b.getInt(), b.getBool(), b.getBool(), b.getBool()),
                    serverVersion = b.getString(),
                )
                2 -> ParticipantInfo(
                    participant = ParticipantId(b.getInt()),
                    player = b.getOptional { getUuid() },
                    name = b.getString(),
                    muted = b.getBool(),
                    group = b.getOptional { GroupId(getInt()) },
                )
                3 -> ParticipantRemoved(ParticipantId(b.getInt()))
                4 -> GroupState(
                    group = GroupId(b.getInt()),
                    name = b.getString(),
                    owner = b.getOptional { ParticipantId(getInt()) },
                    isolated = b.getBool(),
                    hasPassword = b.getBool(),
                    members = List(b.getShort().toInt() and 0xFFFF) { ParticipantId(b.getInt()) },
                )
                5 -> GroupRemoved(GroupId(b.getInt()))
                6 -> SelfState(
                    group = b.getOptional { GroupId(getInt()) },
                    channels = List(b.getShort().toInt() and 0xFFFF) { ChannelId(b.getString()) }.toSet(),
                    muted = b.getBool(),
                    canTalk = b.getBool(),
                    canWhisper = b.getBool(),
                    canCreateGroups = b.getBool(),
                    isAdmin = b.getBool(),
                )
                7 -> ChannelList(
                    List(b.getShort().toInt() and 0xFFFF) {
                        ChannelInfo(ChannelId(b.getString()), b.getString(), b.getBool(), b.getBool())
                    },
                )
                8 -> Notice(NoticeLevel.fromId(b.get().toInt()), b.getString())
                9 -> Disconnect(b.getString())
                10 -> CategoryList(
                    List(b.getShort().toInt() and 0xFFFF) { CategoryInfo(b.get().toInt() and 0xFF, b.getString(), b.getString()) },
                )
                11 -> CallState(CallPhase.fromId(b.get().toInt()), b.getOptional { ParticipantId(getInt()) })
                12 -> b.getAvatar()
                32 -> ClientHello(b.getShort().toInt() and 0xFFFF, b.getString())
                33 -> GroupCreate(b.getString(), b.getOptional { getString() }, b.getBool())
                34 -> GroupJoin(GroupId(b.getInt()), b.getOptional { getString() })
                35 -> GroupLeave
                36 -> ChannelJoin(ChannelId(b.getString()))
                37 -> ChannelLeave(ChannelId(b.getString()))
                38 -> SetLocalVolume(ParticipantId(b.getInt()), b.getFloat())
                39 -> ChannelSelect(b.getOptional { ChannelId(getString()) })
                40 -> CallStart(ParticipantId(b.getInt()))
                41 -> CallAccept
                42 -> CallEnd
                64 -> WebSpectate(b.getOptional { getUuid() })
                65 -> WebVirtualPosition(b.getString(), b.getDouble(), b.getDouble(), b.getDouble())
                66 -> WebBroadcast(b.getBool())
                else -> throw ProtocolException("Unknown control message id $id")
            }
        } catch (e: java.nio.BufferUnderflowException) {
            throw ProtocolException("Truncated control message")
        }
    }

    /** Relayed from another player's client, so everything is bounds-checked here. */
    private fun ByteBuffer.getAvatar() = CallAvatar(
        headYaw = getFinite(),
        pitch = getFinite(),
        walkSpeed = getFinite(),
        crouching = getBool(),
        skyColor = getInt(),
        fogColor = getInt(),
        equipment = (getShort().toInt() and 0xFFFF).let { count ->
            if (count > MAX_AVATAR_ITEMS) throw ProtocolException("Too many avatar items: $count")
            List(count) { getString().also { if (it.length > MAX_ITEM_ID) throw ProtocolException("Item id too long") } }
        },
    )

    // ---- primitives ------------------------------------------------------------------------------------

    private fun ByteBuffer.putString(s: String): ByteBuffer {
        val bytes = s.toByteArray(Charsets.UTF_8)
        if (bytes.size > 0xFFFF) throw ProtocolException("String too long")
        putShort(bytes.size.toShort())
        return put(bytes)
    }

    private fun ByteBuffer.getString(): String {
        val len = getShort().toInt() and 0xFFFF
        if (len > remaining()) throw ProtocolException("Bad string length")
        val bytes = ByteArray(len); get(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun ByteBuffer.putBool(v: Boolean): ByteBuffer = put(if (v) 1 else 0)
    private fun ByteBuffer.getBool(): Boolean = get().toInt() != 0

    private fun ByteBuffer.getFinite(): Float = getFloat().also { if (!it.isFinite()) throw ProtocolException("Bad number") }

    private fun ByteBuffer.putUuid(u: UUID): ByteBuffer = putLong(u.mostSignificantBits).putLong(u.leastSignificantBits)
    private fun ByteBuffer.getUuid(): UUID = UUID(getLong(), getLong())

    private inline fun <T : Any> ByteBuffer.putOptional(v: T?, write: ByteBuffer.(T) -> Unit): ByteBuffer {
        if (v == null) return put(0)
        put(1); write(v)
        return this
    }

    private inline fun <T : Any> ByteBuffer.getOptional(read: ByteBuffer.() -> T): T? =
        if (get().toInt() == 0) null else read()
}
