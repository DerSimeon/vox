package lol.simeon.vox.core.protocol

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.GroupId
import lol.simeon.vox.api.ParticipantId
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ControlCodecTest {
    private val uuid = UUID.randomUUID()

    private val avatar = ControlMessage.CallAvatar(
        headYaw = -20f, pitch = 45f, walkSpeed = 0.5f, crouching = true, skyColor = 0x78A7FF, fogColor = 0xC0D8FF,
        equipment = listOf("minecraft:iron_helmet", "", "", "", "minecraft:clock", ""),
    )

    private val samples: List<ControlMessage> = listOf(
        ControlMessage.ServerInfo(
            sessionId = 1234,
            secret = ByteArray(16) { it.toByte() },
            voiceHost = "",
            voicePort = 24454,
            participantId = ParticipantId(7),
            settings = VoiceSettings(48f, 12f, 1000, 10000, groupsEnabled = true, occlusionEnabled = false, showSpeakers = false),
            serverVersion = "0.1.0",
        ),
        ControlMessage.ParticipantInfo(ParticipantId(1), uuid, "Steve", muted = false, group = GroupId(3)),
        ControlMessage.ParticipantInfo(ParticipantId(2), null, "web-admin", muted = true, group = null),
        ControlMessage.ParticipantRemoved(ParticipantId(1)),
        ControlMessage.GroupState(
            GroupId(3), "party", ParticipantId(1),
            isolated = true, hasPassword = true, members = listOf(ParticipantId(1), ParticipantId(5)),
        ),
        ControlMessage.GroupRemoved(GroupId(3)),
        ControlMessage.SelfState(
            GroupId(3), setOf(ChannelId("staff"), ChannelId("events")),
            muted = false, canTalk = true, canWhisper = true, canCreateGroups = false, isAdmin = true,
        ),
        ControlMessage.ChannelList(listOf(ChannelInfo(ChannelId("staff"), "Staff", positional = false, joinable = true))),
        ControlMessage.Notice(NoticeLevel.WARN, "hello wörld ✓"),
        ControlMessage.Disconnect("bye"),
        ControlMessage.ClientHello(1, "vox-fabric 0.1.0"),
        ControlMessage.GroupCreate("party", "pw", isolated = false),
        ControlMessage.GroupCreate("party", null, isolated = true),
        ControlMessage.GroupJoin(GroupId(3), "pw"),
        ControlMessage.GroupLeave,
        ControlMessage.ChannelJoin(ChannelId("staff")),
        ControlMessage.ChannelLeave(ChannelId("staff")),
        ControlMessage.ChannelSelect(ChannelId("staff")),
        ControlMessage.ChannelSelect(null),
        ControlMessage.SetLocalVolume(ParticipantId(9), 0.25f),
        ControlMessage.CallState(CallPhase.INCOMING, ParticipantId(4)),
        ControlMessage.CallState(CallPhase.IDLE, null),
        avatar,
        ControlMessage.CallStart(ParticipantId(4)),
        ControlMessage.CallAccept,
        ControlMessage.CallEnd,
        ControlMessage.WebSpectate(uuid),
        ControlMessage.WebSpectate(null),
        ControlMessage.WebVirtualPosition("minecraft:overworld", 1.5, 64.0, -3.25),
        ControlMessage.WebBroadcast(true),
    )

    @Test
    fun `every message round trips`() {
        for (m in samples) {
            val decoded = ControlCodec.decode(ControlCodec.encode(m))
            assertEquals(m, decoded, "round trip of ${m::class.simpleName}")
        }
    }

    @Test
    fun `hostile avatars are protocol errors`() {
        val bad = listOf(
            avatar.copy(pitch = Float.NaN),
            avatar.copy(equipment = List(7) { "" }),
            avatar.copy(equipment = listOf("x".repeat(300))),
        )
        for (m in bad) assertFailsWith<ProtocolException> { ControlCodec.decode(ControlCodec.encode(m)) }
    }

    @Test
    fun `unknown id and truncation are protocol errors`() {
        assertFailsWith<ProtocolException> { ControlCodec.decode(byteArrayOf(127)) }
        val bytes = ControlCodec.encode(ControlMessage.Disconnect("some reason"))
        assertFailsWith<ProtocolException> { ControlCodec.decode(bytes.copyOf(bytes.size - 3)) }
    }
}
