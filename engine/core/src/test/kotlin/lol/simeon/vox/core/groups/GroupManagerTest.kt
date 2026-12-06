package lol.simeon.vox.core.groups

import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.ParticipantId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GroupManagerTest {
    private val gm = GroupManager(listOf(ChannelDefinition(ChannelId("staff"), "Staff", permission = "vox.admin")))
    private val a = ParticipantId(1)
    private val b = ParticipantId(2)
    private val c = ParticipantId(3)

    @Test
    fun `create join leave disband lifecycle`() {
        val g = gm.create(a, "party", null, isolated = false)
        assertEquals(setOf(a), gm.groupMembers(g.id).toSet())
        assertEquals(GroupManager.JoinResult.Joined, gm.join(b, g.id, null))
        assertEquals(g, gm.groupOf(b))
        gm.leave(a)
        assertEquals(b, gm.group(g.id)!!.owner, "ownership transfers")
        gm.leave(b)
        assertNull(gm.group(g.id), "empty group disbanded")
    }

    @Test
    fun `passwords are checked and never stored in plaintext`() {
        val g = gm.create(a, "secret", "hunter2", isolated = true)
        assertTrue(g.hasPassword)
        assertFalse(g.passwordHash!!.contentEquals("hunter2".toByteArray()))
        assertEquals(GroupManager.JoinResult.WrongPassword, gm.join(b, g.id, "wrong"))
        assertEquals(GroupManager.JoinResult.WrongPassword, gm.join(b, g.id, null))
        assertEquals(GroupManager.JoinResult.Joined, gm.join(b, g.id, "hunter2"))
        assertEquals(GroupManager.JoinResult.NoSuchGroup, gm.join(c, lol.simeon.vox.api.GroupId(999), null))
        assertTrue(gm.isIsolated(g.id))
    }

    @Test
    fun `joining another group leaves the previous one`() {
        val g1 = gm.create(a, "one", null, false)
        val g2 = gm.create(b, "two", null, false)
        gm.join(a, g2.id, null)
        assertNull(gm.group(g1.id))
        assertEquals(setOf(a, b), gm.groupMembers(g2.id).toSet())
    }

    @Test
    fun `channels membership and forget`() {
        assertTrue(gm.joinChannel(a, ChannelId("staff")))
        assertFalse(gm.joinChannel(a, ChannelId("nope")))
        assertEquals(setOf(a), gm.channelMembers(ChannelId("staff")).toSet())
        assertEquals(setOf(ChannelId("staff")), gm.channelsOf(a))
        gm.create(a, "g", null, false)
        gm.forget(a)
        assertTrue(gm.channelMembers(ChannelId("staff")).isEmpty())
        assertNull(gm.groupOf(a))
    }
}
