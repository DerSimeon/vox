package lol.simeon.vox.core.transport

/** Millisecond clock; injectable so simulations can drive time deterministically. */
fun interface Clock {
    fun millis(): Long

    companion object {
        val SYSTEM = Clock { System.currentTimeMillis() }
    }
}
