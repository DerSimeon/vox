package lol.simeon.vox.core.protocol

/** Direction a packet travels; part of the GCM nonce so client and server sequence spaces never collide. */
enum class Direction(val id: Byte) {
    CLIENT_TO_SERVER(0),
    SERVER_TO_CLIENT(1);

    val opposite: Direction get() = if (this == CLIENT_TO_SERVER) SERVER_TO_CLIENT else CLIENT_TO_SERVER
}
