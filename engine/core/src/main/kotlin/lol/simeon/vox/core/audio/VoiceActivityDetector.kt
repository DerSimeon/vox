package lol.simeon.vox.core.audio

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Energy-based voice activity detector with hysteresis. Opens when a frame's RMS level exceeds
 * [openThresholdDb], closes after [hangoverFrames] consecutive frames below [closeThresholdDb].
 * Levels are dBFS (0 = full scale, typical speech -30..-10, silence < -60).
 */
class VoiceActivityDetector(
    var openThresholdDb: Float = -40f,
    var closeThresholdDb: Float = -45f,
    /** 20 ms frames to keep the gate open after the level drops (avoids clipping word endings). */
    var hangoverFrames: Int = 15,
) {
    var isOpen: Boolean = false
        private set
    var lastLevelDb: Float = -100f
        private set
    private var belowCount = 0

    /** @return true if the frame should be transmitted. */
    fun process(pcm: ShortArray, samples: Int = pcm.size): Boolean {
        lastLevelDb = levelDb(pcm, samples)
        if (isOpen) {
            if (lastLevelDb < closeThresholdDb) {
                if (++belowCount > hangoverFrames) { isOpen = false; belowCount = 0 }
            } else {
                belowCount = 0
            }
        } else if (lastLevelDb >= openThresholdDb) {
            isOpen = true
            belowCount = 0
        }
        return isOpen
    }

    fun reset() { isOpen = false; belowCount = 0; lastLevelDb = -100f }

    companion object {
        fun levelDb(pcm: ShortArray, samples: Int = pcm.size): Float {
            if (samples == 0) return -100f
            var sum = 0.0
            for (i in 0 until samples) {
                val s = pcm[i] / 32768.0
                sum += s * s
            }
            val rms = sqrt(sum / samples)
            return if (rms < 1e-9) -100f else (20 * log10(rms)).toFloat()
        }
    }
}
