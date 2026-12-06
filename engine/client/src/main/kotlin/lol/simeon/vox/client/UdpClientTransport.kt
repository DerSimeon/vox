package lol.simeon.vox.client

import lol.simeon.vox.core.protocol.Protocol
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.AsynchronousCloseException
import java.nio.channels.ClosedChannelException
import java.nio.channels.DatagramChannel

/** Connected UDP socket to the voice server with a receive thread. */
class UdpClientTransport(host: String, port: Int, private val onReceive: (ByteBuffer) -> Unit) : ClientTransport {
    private val channel: DatagramChannel = DatagramChannel.open().apply { connect(InetSocketAddress(host, port)) }

    @Volatile
    private var running = true

    init {
        Thread(::receiveLoop, "vox-client-udp").apply { isDaemon = true }.start()
    }

    override fun send(data: ByteArray) {
        try {
            channel.write(ByteBuffer.wrap(data))
        } catch (e: java.io.IOException) {
            // port unreachable etc.; handshake retry / keepalive timeout deal with it
        }
    }

    private fun receiveLoop() {
        val buf = ByteBuffer.allocateDirect(Protocol.MAX_PACKET_SIZE + 64)
        while (running) {
            buf.clear()
            try {
                channel.read(buf)
            } catch (e: AsynchronousCloseException) {
                break
            } catch (e: ClosedChannelException) {
                break
            } catch (e: java.io.IOException) {
                continue
            }
            buf.flip()
            if (buf.hasRemaining()) onReceive(buf)
        }
    }

    override fun close() {
        running = false
        channel.close()
    }

    companion object : ClientTransport.Factory {
        override fun open(host: String, port: Int, onReceive: (ByteBuffer) -> Unit): ClientTransport =
            UdpClientTransport(host, port, onReceive)
    }
}
