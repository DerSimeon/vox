package lol.simeon.vox.server.sim

import java.util.PriorityQueue
import kotlin.random.Random

/**
 * Deterministic lossy/jittery datagram network. Packets are queued with a delivery time and handed to
 * their destination when [pump] is called with a clock past that time. Reordering falls out of jitter.
 */
class SimulatedNetwork(private val clock: FakeClock, seed: Int = 42) {
    var lossPercent: Int = 0
    var baseLatencyMs: Long = 20
    var jitterMs: Long = 0
    var duplicatePercent: Int = 0

    private val random = Random(seed)
    private var order = 0L

    private class Queued(val at: Long, val order: Long, val data: ByteArray, val deliver: (ByteArray) -> Unit) : Comparable<Queued> {
        override fun compareTo(other: Queued): Int = if (at != other.at) at.compareTo(other.at) else order.compareTo(other.order)
    }

    private val queue = PriorityQueue<Queued>()

    var sent = 0L; private set
    var dropped = 0L; private set
    var delivered = 0L; private set

    fun send(data: ByteArray, deliver: (ByteArray) -> Unit) {
        sent++
        if (random.nextInt(100) < lossPercent) { dropped++; return }
        enqueue(data, deliver)
        if (random.nextInt(100) < duplicatePercent) enqueue(data, deliver)
    }

    private fun enqueue(data: ByteArray, deliver: (ByteArray) -> Unit) {
        val jitter = if (jitterMs > 0) random.nextLong(-jitterMs, jitterMs + 1) else 0
        queue += Queued(clock.now + (baseLatencyMs + jitter).coerceAtLeast(0), order++, data.copyOf(), deliver)
    }

    fun pump() {
        while (queue.isNotEmpty() && queue.peek().at <= clock.now) {
            val q = queue.poll()
            delivered++
            q.deliver(q.data)
        }
    }

    fun flush() {
        while (queue.isNotEmpty()) queue.poll().let { delivered++; it.deliver(it.data) }
    }
}
