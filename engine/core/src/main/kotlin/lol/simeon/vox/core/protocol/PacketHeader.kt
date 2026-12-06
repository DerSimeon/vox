package lol.simeon.vox.core.protocol

/** Plaintext part of a datagram. */
data class PacketHeader(val type: PacketType, val sessionId: Int, val sequence: Int)
