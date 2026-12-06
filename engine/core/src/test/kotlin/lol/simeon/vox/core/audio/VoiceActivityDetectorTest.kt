package lol.simeon.vox.core.audio

import lol.simeon.vox.core.testing.Signals
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VoiceActivityDetectorTest {
    @Test
    fun `silence stays closed, speech opens, hangover keeps open, then closes`() {
        val vad = VoiceActivityDetector(openThresholdDb = -40f, closeThresholdDb = -45f, hangoverFrames = 3)
        val silence = ShortArray(960)
        val loud = Signals.sine(amplitude = 0.3)
        assertFalse(vad.process(silence))
        assertTrue(vad.process(loud))
        assertTrue(vad.isOpen)
        assertTrue(vad.process(silence))
        assertTrue(vad.process(silence))
        assertTrue(vad.process(silence))
        assertFalse(vad.process(silence))
    }

    @Test
    fun `level computation is dBFS`() {
        assertEquals(-100f, VoiceActivityDetector.levelDb(ShortArray(960)))
        val full = Signals.sine(amplitude = 1.0)
        val db = VoiceActivityDetector.levelDb(full)
        assertTrue(db > -3.5f && db < -2.5f, "full-scale sine RMS is about -3 dBFS, got $db")
    }
}
