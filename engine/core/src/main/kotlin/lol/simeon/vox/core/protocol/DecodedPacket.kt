package lol.simeon.vox.core.protocol

/** A packet that was successfully authenticated and parsed. */
class DecodedPacket(val sessionId: Int, val sequence: Int, val packet: VoicePacket)
