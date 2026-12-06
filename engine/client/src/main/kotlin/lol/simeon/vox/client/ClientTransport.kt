package lol.simeon.vox.client

import java.nio.ByteBuffer

/** Unreliable datagram link from the client to the voice server. */
interface ClientTransport : AutoCloseable {
    fun send(data: ByteArray)

    /** Creates a transport; [onReceive] is invoked on the transport's thread for every datagram. */
    fun interface Factory {
        fun open(host: String, port: Int, onReceive: (ByteBuffer) -> Unit): ClientTransport
    }
}
