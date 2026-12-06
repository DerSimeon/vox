package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.Identity
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoiceCategory
import lol.simeon.vox.core.audio.GainCurve
import lol.simeon.vox.core.groups.ChannelDefinition
import lol.simeon.vox.core.groups.GroupManager
import lol.simeon.vox.core.protocol.VoiceFlags
import lol.simeon.vox.core.protocol.VoicePacket
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RouterTest {
    private val groups = GroupManager(listOf(ChannelDefinition(ChannelId("staff"), "Staff")))
    private val volumes = VolumeTable()
    private val config = RoutingConfig(maxDistance = 20.0, whisperDistance = 5.0, gainCurve = GainCurve.linear(0.0))
    private val router = Router(config, groups, volumes)

    private val states = LinkedHashMap<ParticipantId, ParticipantState>()
    private val poses = LinkedHashMap<ParticipantId, Pose>()

    private fun player(
        id: Int,
        x: Double,
        world: String = "overworld",
        mutate: (ParticipantState) -> ParticipantState = { it },
    ): ParticipantId {
        val pid = ParticipantId(id)
        states[pid] = mutate(ParticipantState(pid, Identity.Player(UUID.randomUUID(), "p$id")))
        poses[pid] = Pose(world, x, 64.0, 0.0)
        return pid
    }

    private fun web(id: Int, mutate: (ParticipantState) -> ParticipantState): ParticipantId {
        val pid = ParticipantId(id)
        states[pid] = mutate(ParticipantState(pid, Identity.WebUser("web$id", null)))
        return pid
    }

    private fun route(speaker: ParticipantId, flags: Int = 0): Map<ParticipantId, VoicePacket.VoiceDown> {
        val snapshot = WorldSnapshot(poses, 1, config.maxDistance)
        return router.route(speaker, VoicePacket.VoiceUp(1, flags, byteArrayOf(1, 2, 3)), snapshot, states)
            .associate { it.listener to it.packet }
    }

    @Test
    fun `proximity gain falls off linearly and out of range hears nothing`() {
        val s = player(1, 0.0)
        val near = player(2, 5.0)
        val far = player(3, 15.0)
        val out = player(4, 25.0)
        val other = player(5, 1.0, world = "nether")
        val r = route(s)
        assertEquals(setOf(near, far), r.keys)
        assertEquals(0.75f, r[near]!!.gain, 0.01f)
        assertEquals(0.25f, r[far]!!.gain, 0.01f)
        assertEquals(VoiceCategory.PROXIMITY, r[near]!!.category)
        assertEquals(0f, r[near]!!.x)
        assertTrue(out !in r && other !in r)
    }

    @Test
    fun `whisper shrinks range`() {
        val s = player(1, 0.0)
        val near = player(2, 3.0)
        player(3, 8.0)
        val r = route(s, VoiceFlags.WHISPER)
        assertEquals(setOf(near), r.keys)
    }

    @Test
    fun `muted speaker and deafened listener`() {
        val s = player(1, 0.0) { it.copy(muted = true) }
        player(2, 1.0)
        assertTrue(route(s).isEmpty())
        val s2 = player(3, 0.0)
        player(4, 1.0) { it.copy(deafened = true) }
        assertEquals(setOf(ParticipantId(1), ParticipantId(2)), route(s2).keys)
    }

    @Test
    fun `server volume table scales and can silence`() {
        val s = player(1, 0.0)
        val l = player(2, 0.0)
        val l2 = player(3, 0.0)
        volumes[l, s] = 0.5f
        volumes[l2, s] = 0f
        val r = route(s)
        assertEquals(0.5f, r[l]!!.gain)
        assertTrue(l2 !in r)
    }

    @Test
    fun `group members hear at full gain regardless of distance, non-isolated keeps proximity`() {
        val s = player(1, 0.0)
        val member = player(2, 500.0)
        val nearby = player(3, 2.0)
        val g = groups.create(s, "party", null, isolated = false)
        groups.join(member, g.id, null)
        states[s] = states[s]!!.copy(group = g.id)
        states[member] = states[member]!!.copy(group = g.id)
        val r = route(s)
        assertEquals(VoiceCategory.GROUP, r[member]!!.category)
        assertEquals(1f, r[member]!!.gain)
        assertEquals(VoiceCategory.PROXIMITY, r[nearby]!!.category)
    }

    @Test
    fun `isolated group and group-only flag suppress proximity`() {
        val s = player(1, 0.0)
        val member = player(2, 500.0)
        player(3, 2.0)
        val g = groups.create(s, "party", null, isolated = true)
        groups.join(member, g.id, null)
        states[s] = states[s]!!.copy(group = g.id)
        assertEquals(setOf(member), route(s).keys)

        val g2 = groups.create(s, "open", null, isolated = false)
        groups.join(member, g2.id, null)
        states[s] = states[s]!!.copy(group = g2.id)
        assertEquals(setOf(member), route(s, VoiceFlags.GROUP_ONLY).keys)
    }

    @Test
    fun `channel flag routes to channel members only`() {
        val s = player(1, 0.0) { it.copy(channels = setOf(ChannelId("staff")), activeChannel = ChannelId("staff")) }
        val mod = player(2, 900.0) { it.copy(channels = setOf(ChannelId("staff"))) }
        val nearby = player(3, 1.0)
        groups.joinChannel(s, ChannelId("staff"))
        groups.joinChannel(mod, ChannelId("staff"))
        val r = route(s, VoiceFlags.CHANNEL)
        assertEquals(setOf(mod), r.keys)
        assertEquals(VoiceCategory.CHANNEL, r[mod]!!.category)
        // without flag: proximity only
        assertEquals(setOf(nearby), route(s).keys)
    }

    @Test
    fun `broadcast reaches everyone`() {
        val s = web(1) { it.copy(broadcast = true) }
        val a = player(2, 0.0)
        val b = player(3, 5000.0, world = "end")
        val r = route(s)
        assertEquals(setOf(a, b), r.keys)
        assertEquals(VoiceCategory.GLOBAL, r[a]!!.category)
    }

    @Test
    fun `spectator hears target's voice and what target hears`() {
        val target = player(1, 0.0)
        val talker = player(2, 10.0)
        val spectator = web(3) { it.copy(spectating = target) }
        val silentFar = player(4, 100.0)

        val r1 = route(target)
        assertEquals(VoiceCategory.SPECTATE, r1[spectator]!!.category)
        assertEquals(1f, r1[spectator]!!.gain)

        val r2 = route(talker)
        assertEquals(VoiceCategory.SPECTATE, r2[spectator]!!.category)
        assertEquals(r2[target]!!.gain, r2[spectator]!!.gain)

        assertTrue(spectator !in route(silentFar))
    }

    @Test
    fun `web user with virtual position is heard in proximity`() {
        val s = web(1) { it.copy(virtualPose = Pose("overworld", 0.0, 64.0, 0.0)) }
        val near = player(2, 4.0)
        val r = route(s)
        assertEquals(setOf(near), r.keys)
        assertEquals(0.8f, r[near]!!.gain, 0.01f)
    }

    @Test
    fun `occlusion provider scales gain and respects occlusion scale`() {
        router.occlusion = OcclusionProvider { _, _, _, _ -> 0.5f }
        val s = player(1, 0.0)
        val l = player(2, 0.0)
        assertEquals(0.5f, route(s)[l]!!.gain)
        states[s] = states[s]!!.copy(occlusionScale = 0f)
        assertEquals(1f, route(s)[l]!!.gain)
        states[s] = states[s]!!.copy(occlusionScale = 0.5f)
        assertEquals(0.75f, route(s)[l]!!.gain)
    }
}
