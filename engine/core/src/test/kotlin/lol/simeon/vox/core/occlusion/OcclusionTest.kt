package lol.simeon.vox.core.occlusion

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose
import lol.simeon.vox.core.testing.FakeWorld
import kotlin.math.abs
import kotlin.math.exp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OcclusionTest {
    @Test
    fun `dda visits every voxel along an axis-aligned segment with correct lengths`() {
        val visited = ArrayList<Triple<Int, Int, Int>>()
        var total = 0.0
        DdaRaycast.trace(0.5, 0.5, 0.5, 3.5, 0.5, 0.5) { x, y, z, len ->
            visited += Triple(x, y, z)
            total += len
            true
        }
        assertEquals(listOf(Triple(0, 0, 0), Triple(1, 0, 0), Triple(2, 0, 0), Triple(3, 0, 0)), visited)
        assertTrue(abs(total - 3.0) < 1e-9, "sum of segment lengths $total")
    }

    @Test
    fun `dda handles diagonal and negative directions`() {
        val visited = ArrayList<Triple<Int, Int, Int>>()
        var total = 0.0
        DdaRaycast.trace(2.5, 2.5, 2.5, -1.5, 0.5, -0.5) { x, y, z, len ->
            visited += Triple(x, y, z)
            total += len
            true
        }
        assertEquals(Triple(2, 2, 2), visited.first())
        assertEquals(Triple(-2, 0, -1), visited.last())
        val expected = Pose("w", 2.5, 2.5, 2.5).distanceTo(Pose("w", -1.5, 0.5, -0.5))
        assertTrue(abs(total - expected) < 1e-9, "total $total vs $expected")
        // consecutive voxels differ by exactly one axis step
        for (i in 1 until visited.size) {
            val a = visited[i - 1]; val b = visited[i]
            val diff = abs(a.first - b.first) + abs(a.second - b.second) + abs(a.third - b.third)
            assertEquals(1, diff, "step from $a to $b")
        }
    }

    @Test
    fun `wall between speaker and listener attenuates, none without`() {
        val world = FakeWorld()
        world.wallX(5, 60, 70, -5, 5, dampening = 0.8f)
        val service = OcclusionService(OcclusionConfig(strength = 1.0f, cacheTtlMs = 0), world)
        val a = Pose("overworld", 0.5, 64.5, 0.5)
        val b = Pose("overworld", 10.5, 64.5, 0.5)
        val clear = Pose("overworld", 0.5, 64.5, 20.5)
        val throughWall = service.trace(a, b)
        assertEquals(exp(-0.8).toFloat(), throughWall, 0.001f)
        assertEquals(1f, service.trace(a, clear))
        // symmetric
        assertEquals(throughWall, service.trace(b, a), 0.0001f)
    }

    @Test
    fun `thicker walls and min gain`() {
        val world = FakeWorld()
        for (x in 5..8) world.wallX(x, 60, 70, -5, 5, dampening = 1.0f)
        val strong = OcclusionService(OcclusionConfig(strength = 2.0f, minGain = 0f), world)
        val floored = OcclusionService(OcclusionConfig(strength = 2.0f, minGain = 0.2f), world)
        val a = Pose("overworld", 0.5, 64.5, 0.5)
        val b = Pose("overworld", 12.5, 64.5, 0.5)
        assertTrue(strong.trace(a, b) < 0.001f)
        assertEquals(0.2f, floored.trace(a, b))
    }

    @Test
    fun `pair cache is reused within ttl and refreshed after`() {
        val world = FakeWorld()
        var now = 0L
        val service = OcclusionService(OcclusionConfig(cacheTtlMs = 100), world) { now }
        val a = Pose("overworld", 0.5, 64.5, 0.5)
        val b = Pose("overworld", 10.5, 64.5, 0.5)
        val s = ParticipantId(1); val l = ParticipantId(2)
        assertEquals(1f, service.gain(s, a, l, b))
        world.wallX(5, 60, 70, -5, 5, 1.0f)
        now = 50
        assertEquals(1f, service.gain(s, a, l, b), "cached")
        assertEquals(1f, service.gain(l, b, s, a), "cache is symmetric")
        now = 150
        assertTrue(service.gain(s, a, l, b) < 1f, "recomputed")
    }

    @Test
    fun `different worlds are fully occluded, disabled is transparent`() {
        val world = FakeWorld()
        val service = OcclusionService(OcclusionConfig(), world)
        assertEquals(0f, service.gain(ParticipantId(1), Pose("a", 0.0, 0.0, 0.0), ParticipantId(2), Pose("b", 0.0, 0.0, 0.0)))
        service.config = OcclusionConfig(enabled = false)
        assertEquals(1f, service.gain(ParticipantId(1), Pose("a", 0.0, 0.0, 0.0), ParticipantId(2), Pose("b", 0.0, 0.0, 0.0)))
    }
}
