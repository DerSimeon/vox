package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpatialHashTest {
    @Test
    fun `finds everything within radius and nothing in other worlds`() {
        val poses = HashMap<ParticipantId, Pose>()
        for (i in 0 until 200) poses[ParticipantId(i)] = Pose("w", (i * 7 % 300).toDouble(), 64.0, (i * 13 % 300).toDouble())
        poses[ParticipantId(999)] = Pose("other", 0.0, 64.0, 0.0)
        val hash = SpatialHash(poses, 32.0)
        val center = Pose("w", 100.0, 64.0, 100.0)
        val radius = 30.0
        val found = hash.query(center, radius).toSet()
        val expected = poses.filter { it.value.world == "w" && it.value.distanceTo(center) <= radius }.keys
        assertTrue(found.containsAll(expected), "missing ${expected - found}")
        assertTrue(ParticipantId(999) !in found)
    }

    @Test
    fun `negative coordinates work`() {
        val poses = mapOf(
            ParticipantId(1) to Pose("w", -1.0, -60.0, -1.0),
            ParticipantId(2) to Pose("w", -40.0, -60.0, -40.0),
        )
        val hash = SpatialHash(poses, 32.0)
        assertEquals(setOf(ParticipantId(1), ParticipantId(2)), hash.query(Pose("w", -10.0, -60.0, -10.0), 32.0).toSet())
    }
}
