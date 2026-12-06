package lol.simeon.vox.core.transport

/** Where sealed datagrams for one peer go: a UDP address, a WebRTC DataChannel, or an in-memory test link. */
fun interface PacketSink {
    fun send(data: ByteArray)
}
