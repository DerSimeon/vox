package lol.simeon.vox.core.crypto

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReplayWindowTest {
    @Test
    fun `accepts fresh, rejects duplicates`() {
        val w = ReplayWindow(128)
        assertTrue(w.accept(0))
        assertTrue(w.accept(1))
        assertFalse(w.accept(1))
        assertFalse(w.accept(0))
        assertTrue(w.accept(2))
    }

    @Test
    fun `accepts reordered packets inside the window`() {
        val w = ReplayWindow(128)
        assertTrue(w.accept(10))
        assertTrue(w.accept(5))
        assertTrue(w.accept(9))
        assertFalse(w.accept(5))
        assertTrue(w.accept(0))
    }

    @Test
    fun `rejects packets older than the window`() {
        val w = ReplayWindow(128)
        assertTrue(w.accept(1000))
        assertFalse(w.accept(1000 - 128))
        assertTrue(w.accept(1000 - 127))
    }

    @Test
    fun `large jump clears window correctly`() {
        val w = ReplayWindow(128)
        assertTrue(w.accept(1))
        assertTrue(w.accept(5000))
        assertTrue(w.accept(4999))
        assertFalse(w.accept(4999))
        assertFalse(w.accept(1))
    }

    @Test
    fun `works across the signed int boundary`() {
        val w = ReplayWindow(128)
        assertTrue(w.accept(Int.MAX_VALUE))
        assertTrue(w.accept(Int.MIN_VALUE))
        assertFalse(w.accept(Int.MAX_VALUE))
        assertTrue(w.accept(Int.MIN_VALUE + 1))
    }
}
