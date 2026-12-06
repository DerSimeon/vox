package lol.simeon.vox.server.sim

import lol.simeon.vox.core.transport.Clock

class FakeClock(var now: Long = 1_000_000L) : Clock {
    override fun millis(): Long = now
    fun advance(ms: Long) { now += ms }
}
