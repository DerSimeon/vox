package lol.simeon.vox.web

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.onvoid.webrtc.CreateSessionDescriptionObserver
import dev.onvoid.webrtc.PeerConnectionFactory
import dev.onvoid.webrtc.PeerConnectionObserver
import dev.onvoid.webrtc.RTCConfiguration
import dev.onvoid.webrtc.RTCDataChannel
import dev.onvoid.webrtc.RTCDataChannelBuffer
import dev.onvoid.webrtc.RTCDataChannelInit
import dev.onvoid.webrtc.RTCDataChannelObserver
import dev.onvoid.webrtc.RTCDataChannelState
import dev.onvoid.webrtc.RTCIceCandidate
import dev.onvoid.webrtc.RTCOfferOptions
import dev.onvoid.webrtc.RTCPeerConnection
import dev.onvoid.webrtc.RTCSdpType
import dev.onvoid.webrtc.RTCSessionDescription
import dev.onvoid.webrtc.SetSessionDescriptionObserver
import dev.onvoid.webrtc.media.audio.AudioDeviceModule
import dev.onvoid.webrtc.media.audio.AudioLayer
import lol.simeon.vox.core.protocol.ControlCodec
import lol.simeon.vox.core.protocol.ControlMessage
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Does what the browser page does, with the JDK WebSocket client and webrtc-java: authenticate, exchange
 * SDP/ICE over the WebSocket, open the "vox" DataChannel, and talk Vox datagrams over it.
 */
class BrowserStandIn(private val wsUrl: String) : AutoCloseable {
    // Dummy audio device, like WebBridge: CI runners and servers have no sound system.
    private val audioDevices = AudioDeviceModule(AudioLayer.kDummyAudio)
    private val factory = PeerConnectionFactory(audioDevices)
    val signaling = LinkedBlockingQueue<JsonObject>()
    val control = LinkedBlockingQueue<ControlMessage>()
    val datagrams = LinkedBlockingQueue<ByteArray>()
    val states = CopyOnWriteArrayList<String>()

    private lateinit var ws: WebSocket
    private var pc: RTCPeerConnection? = null
    private var channel: RTCDataChannel? = null
    private val channelOpen = CompletableFuture<Unit>()

    fun connect() {
        ws = HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(URI.create(wsUrl), object : WebSocket.Listener {
            private val text = StringBuilder()
            private var binary = ByteBuffer.allocate(0)

            override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                text.append(data)
                if (last) {
                    signaling += JsonParser.parseString(text.toString()).asJsonObject
                    text.setLength(0)
                }
                webSocket.request(1)
                return null
            }

            override fun onBinary(webSocket: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*>? {
                val merged = ByteBuffer.allocate(binary.remaining() + data.remaining()).put(binary).put(data).flip()
                if (last) {
                    binary = ByteBuffer.allocate(0)
                    control += ControlCodec.decode(ByteArray(merged.remaining()).also { merged.get(it) })
                } else {
                    binary = merged
                }
                webSocket.request(1)
                return null
            }
        }).get(5, TimeUnit.SECONDS)
    }

    fun auth(token: String): JsonObject {
        send { ws.sendText("""{"type":"auth","token":"$token"}""", true) }
        return awaitSignal("welcome", "error")
    }

    fun sendControl(message: ControlMessage) {
        send { ws.sendBinary(ByteBuffer.wrap(ControlCodec.encode(message)), true) }
    }

    /** Full WebRTC handshake; returns when the DataChannel is open. */
    fun openDataChannel(timeoutS: Long = 15) {
        val peer = factory.createPeerConnection(
            RTCConfiguration(),
            object : PeerConnectionObserver {
                override fun onIceCandidate(candidate: RTCIceCandidate) {
                    val json = JsonObject().apply {
                        addProperty("type", "ice")
                        addProperty("candidate", candidate.sdp)
                        addProperty("sdpMid", candidate.sdpMid)
                        addProperty("sdpMLineIndex", candidate.sdpMLineIndex)
                    }
                    send { ws.sendText(json.toString(), true) }
                }
            },
        )
        pc = peer
        val dc = peer.createDataChannel("vox", RTCDataChannelInit().apply { ordered = false; maxRetransmits = 0 })
        channel = dc
        dc.registerObserver(object : RTCDataChannelObserver {
            override fun onBufferedAmountChange(previousAmount: Long) = Unit
            override fun onStateChange() {
                states += dc.state.name
                if (dc.state == RTCDataChannelState.OPEN) channelOpen.complete(Unit)
            }
            override fun onMessage(buffer: RTCDataChannelBuffer) {
                datagrams += ByteArray(buffer.data.remaining()).also { buffer.data.get(it) }
            }
        })

        val offer = CompletableFuture<RTCSessionDescription>()
        peer.createOffer(RTCOfferOptions(), object : CreateSessionDescriptionObserver {
            override fun onSuccess(description: RTCSessionDescription) { offer.complete(description) }
            override fun onFailure(error: String) { offer.completeExceptionally(IllegalStateException(error)) }
        })
        val local = offer.get(5, TimeUnit.SECONDS)
        setDescription { peer.setLocalDescription(local, it) }
        send { ws.sendText(JsonObject().apply { addProperty("type", "offer"); addProperty("sdp", local.sdp) }.toString(), true) }

        // Answer + trickle ICE from the server until the channel opens.
        val deadline = System.currentTimeMillis() + timeoutS * 1000
        while (!channelOpen.isDone) {
            val msg = signaling.poll(500, TimeUnit.MILLISECONDS)
            if (msg != null) {
                when (msg.get("type").asString) {
                    "answer" -> {
                        val answer = RTCSessionDescription(RTCSdpType.ANSWER, msg.get("sdp").asString)
                        setDescription { peer.setRemoteDescription(answer, it) }
                    }
                    "ice" -> peer.addIceCandidate(
                        RTCIceCandidate(msg.get("sdpMid").asString, msg.get("sdpMLineIndex").asInt, msg.get("candidate").asString),
                    )
                    "error" -> error("signaling error: ${msg.get("message").asString}")
                    else -> Unit
                }
            }
            check(System.currentTimeMillis() < deadline) { "DataChannel did not open in time; states=$states" }
        }
    }

    fun sendDatagram(bytes: ByteArray) {
        channel!!.send(RTCDataChannelBuffer(ByteBuffer.wrap(bytes), true))
    }

    fun awaitSignal(vararg types: String, timeoutS: Long = 5): JsonObject {
        val deadline = System.currentTimeMillis() + timeoutS * 1000
        while (System.currentTimeMillis() < deadline) {
            val msg = signaling.poll(200, TimeUnit.MILLISECONDS) ?: continue
            if (msg.get("type").asString in types) return msg
        }
        error("no ${types.toList()} signal received")
    }

    private fun setDescription(op: (SetSessionDescriptionObserver) -> Unit) {
        val done = CompletableFuture<Unit>()
        op(object : SetSessionDescriptionObserver {
            override fun onSuccess() { done.complete(Unit) }
            override fun onFailure(error: String) { done.completeExceptionally(IllegalStateException(error)) }
        })
        done.get(5, TimeUnit.SECONDS)
    }

    /**
     * The JDK WebSocket allows one send in flight; a second throws "Send pending". ICE candidates arrive on
     * WebRTC threads while the test thread sends the offer, so every send goes through here.
     */
    @Synchronized
    private fun send(op: () -> CompletableFuture<WebSocket>) {
        op().join()
    }

    override fun close() {
        runCatching { channel?.close() }
        runCatching { pc?.close() }
        runCatching { ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye").get(2, TimeUnit.SECONDS) }
        factory.dispose()
        audioDevices.dispose()
    }
}
