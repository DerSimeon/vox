package lol.simeon.vox.web

import dev.onvoid.webrtc.PeerConnectionFactory
import dev.onvoid.webrtc.media.audio.AudioDeviceModule
import dev.onvoid.webrtc.media.audio.AudioLayer
import io.netty.bootstrap.ServerBootstrap
import io.netty.channel.Channel
import io.netty.channel.ChannelInitializer
import io.netty.channel.EventLoopGroup
import io.netty.channel.nio.NioEventLoopGroup
import io.netty.channel.socket.SocketChannel
import io.netty.channel.socket.nio.NioServerSocketChannel
import io.netty.handler.codec.http.HttpObjectAggregator
import io.netty.handler.codec.http.HttpServerCodec
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler
import io.netty.handler.ssl.SslContext
import lol.simeon.vox.server.VoiceServer
import lol.simeon.vox.server.web.WebBridgeApi
import lol.simeon.vox.server.web.WebBridgeConfig
import lol.simeon.vox.server.web.WebTokenStore
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.logging.Logger

/**
 * HTTP + WebSocket signaling server and WebRTC peer factory. Each browser gets a [WebSession]; its
 * DataChannel becomes a regular datagram path into the [VoiceServer].
 */
class WebBridge : WebBridgeApi {
    private val logger = Logger.getLogger("vox-web")

    private var boss: EventLoopGroup? = null
    private var workers: EventLoopGroup? = null
    private var channel: Channel? = null
    private var factory: PeerConnectionFactory? = null
    private var audioDevices: AudioDeviceModule? = null
    private var config = WebBridgeConfig()
    internal val sessions = ConcurrentHashMap<Int, WebSession>()
    private val sessionIds = AtomicInteger()

    override val publicUrl: String
        get() {
            val scheme = if (config.tlsCertChainPem.isNotEmpty()) "https" else "http"
            val host = config.publicHost.ifEmpty { InetAddress.getLocalHost().hostAddress }
            return "$scheme://$host:$port"
        }

    override val sessionCount: Int get() = sessions.size

    override val port: Int get() = (channel?.localAddress() as? java.net.InetSocketAddress)?.port ?: config.port

    override fun start(server: VoiceServer, config: WebBridgeConfig, tokens: WebTokenStore) {
        this.config = config
        val ssl: SslContext? = TlsSupport.fromConfig(config)
        // Dummy audio device: the bridge only uses DataChannels. The platform module opens PulseAudio/ALSA on
        // Linux and aborts the whole JVM (SIGABRT) on a headless server where neither is available.
        val audioDevices = AudioDeviceModule(AudioLayer.kDummyAudio)
        this.audioDevices = audioDevices
        val factory = PeerConnectionFactory(audioDevices)
        this.factory = factory
        val boss = NioEventLoopGroup(1, daemonThreads("vox-web-boss"))
        val workers = NioEventLoopGroup(2, daemonThreads("vox-web-worker"))
        this.boss = boss
        this.workers = workers
        val bridge = this
        val bootstrap = ServerBootstrap()
            .group(boss, workers)
            .channel(NioServerSocketChannel::class.java)
            .childHandler(object : ChannelInitializer<SocketChannel>() {
                override fun initChannel(ch: SocketChannel) {
                    val p = ch.pipeline()
                    if (ssl != null) p.addLast(ssl.newHandler(ch.alloc()))
                    p.addLast(HttpServerCodec())
                    p.addLast(HttpObjectAggregator(64 * 1024))
                    p.addLast(HttpStaticHandler(config))
                    p.addLast(WebSocketServerProtocolHandler("/ws", null, true, 64 * 1024))
                    val session = WebSession(bridge, sessionIds.incrementAndGet(), server, tokens, factory, config, logger)
                    p.addLast(session)
                }
            })
        channel = bootstrap.bind(config.bindAddress, config.port).sync().channel()
        logger.info("Vox web bridge listening on ${config.bindAddress}:${config.port} (${if (ssl != null) "https" else "http"})")
    }

    private fun daemonThreads(name: String) = java.util.concurrent.ThreadFactory { r -> Thread(r, name).apply { isDaemon = true } }

    override fun stop() {
        sessions.values.forEach { it.closeSession("server stopping") }
        sessions.clear()
        channel?.close()?.syncUninterruptibly()
        channel = null
        workers?.shutdownGracefully()
        boss?.shutdownGracefully()
        workers = null
        boss = null
        factory?.dispose()
        factory = null
        audioDevices?.dispose()
        audioDevices = null
    }
}
