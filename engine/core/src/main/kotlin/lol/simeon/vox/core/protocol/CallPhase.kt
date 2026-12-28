package lol.simeon.vox.core.protocol

/** Where a participant stands in a 1:1 call. */
enum class CallPhase(val id: Int) {
    IDLE(0),
    OUTGOING(1),
    INCOMING(2),
    ACTIVE(3);

    companion object {
        fun fromId(id: Int) = entries.firstOrNull { it.id == id } ?: IDLE
    }
}
