package lol.simeon.vox.server

import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.core.transport.PacketSink
import java.net.InetSocketAddress
import java.net.SocketAddress
import java.net.StandardSocketOptions
import java.nio.ByteBuffer
import java.nio.channels.AsynchronousCloseException
import java.nio.channels.ClosedChannelException
import java.nio.channels.DatagramChannel
import java.util.concurrent.ConcurrentHashMap

/**
 * Plain NIO UDP socket feeding a [VoiceServer]. One receive thread; sends happen from any thread
 * (DatagramChannel.send is thread-safe). Address-keyed sinks are cached so routing hot paths do not allocate.
 */
class UdpEndpoint(
    private val server: VoiceServer,
    private val bindAddress: String,
    private val port: Int,
    threadName: String = "vox-udp",
) : AutoCloseable {
    private val channel: DatagramChannel = DatagramChannel.open().apply {
        setOption(StandardSocketOptions.SO_RCVBUF, 1 shl 20)
        setOption(StandardSocketOptions.SO_SNDBUF, 1 shl 20)
    }
    private val sinks = ConcurrentHashMap<SocketAddress, PacketSink>()
    private val thread = Thread({ receiveLoop() }, threadName).apply { isDaemon = true }

    @Volatile
    private var running = false

    val localPort: Int get() = (channel.localAddress as InetSocketAddress).port

    fun start(): UdpEndpoint {
        channel.bind(InetSocketAddress(bindAddress, port))
        running = true
        thread.start()
        return this
    }

    fun sinkFor(address: SocketAddress): PacketSink = sinks.computeIfAbsent(address) { addr ->
        PacketSink { data ->
            try {
                channel.send(ByteBuffer.wrap(data), addr)
            } catch (e: ClosedChannelException) {
                // shutting down
            } catch (e: java.io.IOException) {
                // unreachable peer; UDP is fire and forget
            }
        }
    }

    private fun receiveLoop() {
        val buf = ByteBuffer.allocateDirect(Protocol.MAX_PACKET_SIZE + 64)
        while (running) {
            buf.clear()
            val from = try {
                channel.receive(buf) ?: continue
            } catch (e: AsynchronousCloseException) {
                break
            } catch (e: ClosedChannelException) {
                break
            } catch (e: java.io.IOException) {
                // Windows reports ICMP port unreachable as an exception on the receiving socket; ignore.
                continue
            }
            buf.flip()
            server.onDatagram(buf, sinkFor(from))
        }
    }

    /** Drop cached sinks for peers we have not heard from; call occasionally. */
    fun forget(address: SocketAddress) {
        sinks.remove(address)
    }

    override fun close() {
        running = false
        channel.close()
        thread.interrupt()
    }
}
