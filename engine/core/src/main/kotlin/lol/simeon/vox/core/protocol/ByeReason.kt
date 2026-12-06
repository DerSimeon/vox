package lol.simeon.vox.core.protocol

enum class ByeReason(val id: Int) {
    NORMAL(0),
    TIMEOUT(1),
    KICKED(2),
    SERVER_STOPPING(3),
    PROTOCOL_ERROR(4);

    companion object {
        fun fromId(id: Int) = entries.firstOrNull { it.id == id } ?: PROTOCOL_ERROR
    }
}
