package lol.simeon.vox.core.crypto

/**
 * Sliding anti-replay window (RFC 6479 style) over 32-bit sequence numbers. Accepts each sequence at most
 * once and rejects anything older than [windowSize] below the highest seen.
 */
class ReplayWindow(private val windowSize: Int = 128) {
    init { require(windowSize in 64..4096 && windowSize % 64 == 0) }

    private val bitmap = LongArray(windowSize / 64)
    private var highest: Long = -1

    /** @return true if [sequence] is fresh (and marks it as seen). */
    @Synchronized
    fun accept(sequence: Int): Boolean {
        val seq = sequence.toLong() and 0xFFFF_FFFFL
        if (highest < 0) {
            highest = seq
            set(seq)
            return true
        }
        if (seq > highest) {
            val shift = seq - highest
            if (shift >= windowSize) bitmap.fill(0) else for (i in 1..shift) clear(highest + i)
            highest = seq
            set(seq)
            return true
        }
        if (highest - seq >= windowSize) return false
        if (isSet(seq)) return false
        set(seq)
        return true
    }

    private fun index(seq: Long) = ((seq % windowSize) / 64).toInt()
    private fun bit(seq: Long) = 1L shl ((seq % 64).toInt())
    private fun set(seq: Long) { bitmap[index(seq)] = bitmap[index(seq)] or bit(seq) }
    private fun clear(seq: Long) { bitmap[index(seq)] = bitmap[index(seq)] and bit(seq).inv() }
    private fun isSet(seq: Long) = bitmap[index(seq)] and bit(seq) != 0L
}
