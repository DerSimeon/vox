package lol.simeon.vox.core.protocol

enum class PacketType(val id: Int) {
    HELLO(1),
    HELLO_ACK(2),
    PING(3),
    PONG(4),
    KEEPALIVE(5),
    VOICE_UP(6),
    VOICE_DOWN(7),
    BYE(8);

    companion object {
        private val byId = arrayOfNulls<PacketType>(16).also { arr -> entries.forEach { arr[it.id] = it } }
        fun fromId(id: Int): PacketType? = if (id in 0..15) byId[id] else null
    }
}
