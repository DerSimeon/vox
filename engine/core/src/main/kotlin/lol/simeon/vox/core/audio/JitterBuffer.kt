package lol.simeon.vox.core.audio

import java.util.TreeMap

/**
 * Per-speaker adaptive jitter buffer. Frames are pushed as they arrive (any order) and pulled once every
 * 20 ms by the playback clock. Depth grows when packets arrive late and shrinks when the buffer stays
 * comfortably full. Not thread-safe; owner must serialise push/pull (typically both happen on the audio thread).
 */
class JitterBuffer(
    private val minDepth: Int = 2,
    private val maxDepth: Int = 10,
    initialDepth: Int = 3,
    /** Pulls with an empty buffer before the stream is considered ended. */
    private val idleAfterEmptyPulls: Int = 5,
    private val adaptWindow: Int = 100,
) {
    sealed interface Pull {
        class Frame(val sequence: Int, val data: ByteArray) : Pull
        /** Frame missing. [fecSource] is the *next* frame if available, so the decoder can attempt FEC. */
        class Lost(val sequence: Int, val fecSource: ByteArray?) : Pull
        /** Nothing to play; speaker is silent. */
        data object Idle : Pull
    }

    var targetDepth: Int = initialDepth.coerceIn(minDepth, maxDepth)
        private set

    private val frames = TreeMap<Int, ByteArray>()
    private var primed = false
    private var nextSeq = 0
    private var primingTicks = 0
    private var emptyPulls = 0

    private var windowPulls = 0
    private var windowLate = 0
    private var windowMinBuffered = Int.MAX_VALUE

    var lateCount = 0L; private set
    var lostCount = 0L; private set
    var receivedCount = 0L; private set

    val buffered: Int get() = frames.size
    val isActive: Boolean get() = primed || frames.isNotEmpty()

    fun push(sequence: Int, data: ByteArray) {
        receivedCount++
        if (primed) {
            val delta = sequence - nextSeq
            if (delta < 0) {
                lateCount++; windowLate++
                return
            }
            if (delta > RESET_GAP) {
                reset()
            }
        } else if (frames.isNotEmpty() && Math.abs(sequence - frames.firstKey()) > RESET_GAP) {
            frames.clear()
        }
        frames[sequence] = data
        if (frames.size > maxDepth * 2) {
            // Runaway burst; drop the oldest to bound latency.
            while (frames.size > maxDepth) frames.pollFirstEntry()
            if (primed) nextSeq = frames.firstKey()
        }
    }

    fun pull(): Pull {
        if (!primed) {
            if (frames.isEmpty()) return Pull.Idle
            primingTicks++
            if (frames.size < targetDepth && primingTicks < targetDepth) return Pull.Idle
            primed = true
            primingTicks = 0
            nextSeq = frames.firstKey()
        }

        adaptStep()

        val data = frames.remove(nextSeq)
        if (data != null) {
            emptyPulls = 0
            return Pull.Frame(nextSeq++, data)
        }

        if (frames.isEmpty()) {
            emptyPulls++
            if (emptyPulls > idleAfterEmptyPulls) {
                reset()
                return Pull.Idle
            }
            lostCount++
            return Pull.Lost(nextSeq++, null)
        }

        // Gap before a frame we do have.
        emptyPulls = 0
        lostCount++
        val fec = frames[nextSeq + 1]
        return Pull.Lost(nextSeq++, fec)
    }

    private fun adaptStep() {
        windowPulls++
        windowMinBuffered = minOf(windowMinBuffered, frames.size)
        if (windowPulls < adaptWindow) return
        if (windowLate > 0 && targetDepth < maxDepth) {
            targetDepth++
        } else if (windowLate == 0 && windowMinBuffered > targetDepth && targetDepth > minDepth) {
            targetDepth--
            // Drop one frame so the latency actually shrinks.
            frames.pollFirstEntry()?.let { nextSeq = maxOf(nextSeq, it.key + 1) }
        }
        windowPulls = 0; windowLate = 0; windowMinBuffered = Int.MAX_VALUE
    }

    fun reset() {
        frames.clear()
        primed = false
        primingTicks = 0
        emptyPulls = 0
    }

    private companion object {
        const val RESET_GAP = 500
    }
}
