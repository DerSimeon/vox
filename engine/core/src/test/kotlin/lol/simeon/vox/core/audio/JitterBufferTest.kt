package lol.simeon.vox.core.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class JitterBufferTest {
    private fun frame(seq: Int) = byteArrayOf(seq.toByte())

    @Test
    fun `idle until first frame, then primes after target depth`() {
        val jb = JitterBuffer(minDepth = 2, maxDepth = 8, initialDepth = 3)
        assertIs<JitterBuffer.Pull.Idle>(jb.pull())
        jb.push(100, frame(100))
        assertIs<JitterBuffer.Pull.Idle>(jb.pull())
        jb.push(101, frame(101))
        assertIs<JitterBuffer.Pull.Idle>(jb.pull())
        jb.push(102, frame(102))
        val f = jb.pull()
        assertIs<JitterBuffer.Pull.Frame>(f)
        assertEquals(100, f.sequence)
    }

    @Test
    fun `primes after waiting target ticks even if depth not reached`() {
        val jb = JitterBuffer(initialDepth = 3)
        jb.push(0, frame(0))
        assertIs<JitterBuffer.Pull.Idle>(jb.pull())
        assertIs<JitterBuffer.Pull.Idle>(jb.pull())
        assertIs<JitterBuffer.Pull.Frame>(jb.pull())
    }

    @Test
    fun `reorders out-of-order frames`() {
        val jb = JitterBuffer(initialDepth = 3)
        jb.push(2, frame(2)); jb.push(0, frame(0)); jb.push(1, frame(1))
        val seqs = (0 until 3).map { (jb.pull() as JitterBuffer.Pull.Frame).sequence }
        assertEquals(listOf(0, 1, 2), seqs)
    }

    @Test
    fun `gap yields Lost with fec source from the next frame`() {
        val jb = JitterBuffer(initialDepth = 2)
        jb.push(0, frame(0)); jb.push(2, frame(2)); jb.push(3, frame(3))
        assertIs<JitterBuffer.Pull.Frame>(jb.pull())
        val lost = jb.pull()
        assertIs<JitterBuffer.Pull.Lost>(lost)
        assertEquals(1, lost.sequence)
        assertEquals(2.toByte(), lost.fecSource!![0])
        assertEquals(2, (jb.pull() as JitterBuffer.Pull.Frame).sequence)
        assertEquals(3, (jb.pull() as JitterBuffer.Pull.Frame).sequence)
    }

    @Test
    fun `stream end produces some Lost then Idle and resets`() {
        val jb = JitterBuffer(initialDepth = 2, idleAfterEmptyPulls = 3)
        jb.push(0, frame(0)); jb.push(1, frame(1))
        assertIs<JitterBuffer.Pull.Frame>(jb.pull())
        assertIs<JitterBuffer.Pull.Frame>(jb.pull())
        repeat(3) { assertIs<JitterBuffer.Pull.Lost>(jb.pull()) }
        assertIs<JitterBuffer.Pull.Idle>(jb.pull())
        // new talk burst with fresh sequence numbers works
        jb.push(500, frame(500)); jb.push(501, frame(501))
        assertEquals(500, (jb.pull() as JitterBuffer.Pull.Frame).sequence)
    }

    @Test
    fun `late frames grow target depth`() {
        val jb = JitterBuffer(minDepth = 2, maxDepth = 8, initialDepth = 2, adaptWindow = 10)
        var seq = 0
        repeat(2) { jb.push(seq, frame(seq)); seq++ }
        assertIs<JitterBuffer.Pull.Frame>(jb.pull())
        // simulate: each tick one frame arrives, but frame is one behind what we need
        repeat(12) {
            jb.push(seq - 2, frame(seq - 2)) // late (already pulled)
            jb.push(seq, frame(seq)); seq++
            jb.pull()
        }
        assertTrue(jb.targetDepth > 2, "depth grew to ${jb.targetDepth}")
        assertTrue(jb.lateCount > 0)
    }

    @Test
    fun `stable full buffer shrinks target depth`() {
        val jb = JitterBuffer(minDepth = 2, maxDepth = 8, initialDepth = 5, adaptWindow = 10)
        var seq = 0
        repeat(8) { jb.push(seq, frame(seq)); seq++ }
        repeat(25) {
            jb.push(seq, frame(seq)); seq++
            jb.pull()
        }
        assertTrue(jb.targetDepth < 5, "depth shrank to ${jb.targetDepth}")
    }
}
