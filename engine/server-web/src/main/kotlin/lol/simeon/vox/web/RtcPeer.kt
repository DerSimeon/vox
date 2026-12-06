package lol.simeon.vox.web

import dev.onvoid.webrtc.CreateSessionDescriptionObserver
import dev.onvoid.webrtc.PeerConnectionFactory
import dev.onvoid.webrtc.PeerConnectionObserver
import dev.onvoid.webrtc.PortAllocatorConfig
import dev.onvoid.webrtc.RTCAnswerOptions
import dev.onvoid.webrtc.RTCConfiguration
import dev.onvoid.webrtc.RTCDataChannel
import dev.onvoid.webrtc.RTCDataChannelBuffer
import dev.onvoid.webrtc.RTCDataChannelObserver
import dev.onvoid.webrtc.RTCIceCandidate
import dev.onvoid.webrtc.RTCIceServer
import dev.onvoid.webrtc.RTCPeerConnection
import dev.onvoid.webrtc.RTCPeerConnectionState
import dev.onvoid.webrtc.RTCSdpType
import dev.onvoid.webrtc.RTCSessionDescription
import dev.onvoid.webrtc.SetSessionDescriptionObserver
import lol.simeon.vox.core.transport.PacketSink
import lol.simeon.vox.server.web.WebBridgeConfig
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * One browser's WebRTC peer connection. The browser creates the DataChannel ("vox", unordered, no
 * retransmits); every binary message on it is a Vox datagram, and [send] is the return path.
 */
class RtcPeer(
    factory: PeerConnectionFactory,
    config: WebBridgeConfig,
    private val onIceCandidate: (RTCIceCandidate) -> Unit,
    private val onDatagram: (ByteBuffer, PacketSink) -> Unit,
    private val onStateChange: (RTCPeerConnectionState) -> Unit,
) : PacketSink {
    @Volatile
    private var channel: RTCDataChannel? = null

    @Volatile
    var closed = false
        private set

    private val pc: RTCPeerConnection

    init {
        val rtc = RTCConfiguration()
        if (config.stunServers.isNotEmpty()) {
            rtc.iceServers = listOf(RTCIceServer().apply { urls = config.stunServers })
        }
        if (config.udpPortMin > 0 && config.udpPortMax >= config.udpPortMin) {
            rtc.portAllocatorConfig = PortAllocatorConfig(config.udpPortMin, config.udpPortMax, 0).setDisableTcp(true)
        }
        pc = factory.createPeerConnection(
            rtc,
            object : PeerConnectionObserver {
                override fun onIceCandidate(candidate: RTCIceCandidate) = onIceCandidate.invoke(candidate)
                override fun onDataChannel(dataChannel: RTCDataChannel) = attach(dataChannel)
                override fun onConnectionChange(state: RTCPeerConnectionState) = onStateChange(state)
            },
        )
    }

    private fun attach(dc: RTCDataChannel) {
        channel = dc
        dc.registerObserver(object : RTCDataChannelObserver {
            override fun onBufferedAmountChange(previousAmount: Long) = Unit
            override fun onStateChange() = Unit
            override fun onMessage(buffer: RTCDataChannelBuffer) {
                if (!buffer.binary) return
                val copy = ByteBuffer.allocate(buffer.data.remaining()).put(buffer.data.duplicate()).flip()
                onDatagram(copy, this@RtcPeer)
            }
        })
    }

    override fun send(data: ByteArray) {
        val dc = channel ?: return
        try {
            dc.send(RTCDataChannelBuffer(ByteBuffer.wrap(data), true))
        } catch (e: Exception) {
            // channel closing; the session teardown handles it
        }
    }

    /** Applies the browser's offer and returns our answer SDP. */
    fun answer(offerSdp: String): String {
        await("setRemoteDescription") { pc.setRemoteDescription(RTCSessionDescription(RTCSdpType.OFFER, offerSdp), it) }
        val answer = CompletableFuture<RTCSessionDescription>()
        pc.createAnswer(
            RTCAnswerOptions(),
            object : CreateSessionDescriptionObserver {
                override fun onSuccess(description: RTCSessionDescription) { answer.complete(description) }
                override fun onFailure(error: String) { answer.completeExceptionally(IllegalStateException("createAnswer: $error")) }
            },
        )
        val description = answer.get(TIMEOUT_S, TimeUnit.SECONDS)
        await("setLocalDescription") { pc.setLocalDescription(description, it) }
        return description.sdp
    }

    fun addIceCandidate(candidate: String, sdpMid: String?, sdpMLineIndex: Int) {
        pc.addIceCandidate(RTCIceCandidate(sdpMid, sdpMLineIndex, candidate))
    }

    fun close() {
        if (closed) return
        closed = true
        channel?.let { runCatching { it.unregisterObserver(); it.close() } }
        channel = null
        runCatching { pc.close() }
    }

    private fun await(what: String, op: (SetSessionDescriptionObserver) -> Unit) {
        val done = CompletableFuture<Unit>()
        op(object : SetSessionDescriptionObserver {
            override fun onSuccess() { done.complete(Unit) }
            override fun onFailure(error: String) { done.completeExceptionally(IllegalStateException("$what: $error")) }
        })
        done.get(TIMEOUT_S, TimeUnit.SECONDS)
    }

    private companion object {
        const val TIMEOUT_S = 10L
    }
}
