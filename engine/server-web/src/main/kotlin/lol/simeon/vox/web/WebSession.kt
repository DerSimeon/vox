package lol.simeon.vox.web

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.onvoid.webrtc.PeerConnectionFactory
import dev.onvoid.webrtc.RTCIceCandidate
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.SimpleChannelInboundHandler
import io.netty.handler.codec.http.websocketx.BinaryWebSocketFrame
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame
import io.netty.handler.codec.http.websocketx.WebSocketFrame
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.PermissionResolver
import lol.simeon.vox.core.protocol.ControlCodec
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.protocol.ProtocolException
import lol.simeon.vox.server.ControlSink
import lol.simeon.vox.server.VoiceServer
import lol.simeon.vox.server.web.WebBridgeConfig
import lol.simeon.vox.server.web.WebGrant
import lol.simeon.vox.server.web.WebTokenStore
import java.util.logging.Logger

/**
 * One WebSocket connection = one browser voice session.
 *
 * Text frames carry JSON signaling (`auth`, `offer`, `answer`, `ice`, `error`, `state`); binary frames carry
 * ControlCodec messages in both directions, exactly like the `vox:ctrl` game channel. Once the DataChannel is
 * up, Vox datagrams flow over it and the session is an ordinary participant of the [VoiceServer].
 */
class WebSession(
    private val bridge: WebBridge,
    private val id: Int,
    private val server: VoiceServer,
    private val tokens: WebTokenStore,
    private val factory: PeerConnectionFactory,
    private val config: WebBridgeConfig,
    private val logger: Logger,
) : SimpleChannelInboundHandler<WebSocketFrame>() {
    private var ctx: ChannelHandlerContext? = null
    private var grant: WebGrant? = null
    private var participant: ParticipantId? = null
    private var peer: RtcPeer? = null

    override fun handlerAdded(ctx: ChannelHandlerContext) {
        this.ctx = ctx
    }

    override fun userEventTriggered(ctx: ChannelHandlerContext, evt: Any) {
        if (evt is WebSocketServerProtocolHandler.HandshakeComplete) bridge.sessions[id] = this
        super.userEventTriggered(ctx, evt)
    }

    override fun channelRead0(ctx: ChannelHandlerContext, frame: WebSocketFrame) {
        when (frame) {
            is TextWebSocketFrame -> handleSignaling(frame.text())
            is BinaryWebSocketFrame -> handleControl(frame)
            else -> Unit
        }
    }

    override fun channelInactive(ctx: ChannelHandlerContext) {
        teardown()
        super.channelInactive(ctx)
    }

    override fun exceptionCaught(ctx: ChannelHandlerContext, cause: Throwable) {
        logger.fine("web session $id error: $cause")
        ctx.close()
    }

    // ---- signaling ------------------------------------------------------------------------------------------

    private fun handleSignaling(text: String) {
        val json = try {
            JsonParser.parseString(text).asJsonObject
        } catch (e: RuntimeException) {
            return sendError("malformed json")
        }
        when (json.get("type")?.asString) {
            "auth" -> onAuth(json.get("token")?.asString ?: "")
            "offer" -> onOffer(json.get("sdp")?.asString ?: return sendError("offer without sdp"))
            "ice" -> onIce(json)
            else -> sendError("unknown message type")
        }
    }

    private fun onAuth(token: String) {
        if (participant != null) return sendError("already authenticated")
        val g = tokens.redeem(token) ?: return sendError("invalid or expired token")
        grant = g
        val perms = g.permissions
        val resolver = PermissionResolver { _, key -> key in perms }
        val sink = ControlSink { message -> sendBinary(ControlCodec.encode(message)) }
        val id = server.addWebUser(g.displayName, g.linkedPlayer, resolver, sink)
        participant = id
        send(
            JsonObject().apply {
                addProperty("type", "welcome")
                addProperty("participant", id.value)
                addProperty("name", g.displayName)
                add("permissions", com.google.gson.JsonArray().also { arr -> perms.sorted().forEach { arr.add(it) } })
            },
        )
        logger.info("Web session ${g.displayName} (${g.linkedPlayer}) opened")
    }

    private fun onOffer(sdp: String) {
        participant ?: return sendError("authenticate first")
        peer?.close()
        val rtc = RtcPeer(
            factory,
            config,
            onIceCandidate = { c -> sendIce(c) },
            onDatagram = { data, sink -> server.onDatagram(data, sink) },
            onStateChange = { state -> send(JsonObject().apply { addProperty("type", "state"); addProperty("connection", state.name) }) },
        )
        peer = rtc
        val answer = try {
            rtc.answer(sdp)
        } catch (e: Exception) {
            logger.warning("web session $id: answer failed: $e")
            return sendError("could not create answer")
        }
        send(JsonObject().apply { addProperty("type", "answer"); addProperty("sdp", answer) })
    }

    private fun onIce(json: JsonObject) {
        val p = peer ?: return
        val candidate = json.get("candidate")?.takeIf { !it.isJsonNull }?.asString ?: return
        val mid = json.get("sdpMid")?.takeIf { !it.isJsonNull }?.asString
        val index = json.get("sdpMLineIndex")?.takeIf { !it.isJsonNull }?.asInt ?: 0
        p.addIceCandidate(candidate, mid, index)
    }

    private fun sendIce(c: RTCIceCandidate) {
        send(
            JsonObject().apply {
                addProperty("type", "ice")
                addProperty("candidate", c.sdp)
                addProperty("sdpMid", c.sdpMid)
                addProperty("sdpMLineIndex", c.sdpMLineIndex)
            },
        )
    }

    // ---- control ------------------------------------------------------------------------------------------

    private fun handleControl(frame: BinaryWebSocketFrame) {
        val id = participant ?: return sendError("authenticate first")
        val bytes = ByteArray(frame.content().readableBytes()).also { frame.content().readBytes(it) }
        val message: ControlMessage = try {
            ControlCodec.decode(bytes)
        } catch (e: ProtocolException) {
            return sendError("bad control message: ${e.message}")
        }
        server.handleControl(id, message)
    }

    // ---- io -----------------------------------------------------------------------------------------------------

    private fun send(json: JsonObject) {
        ctx?.channel()?.takeIf { it.isActive }?.writeAndFlush(TextWebSocketFrame(json.toString()))
    }

    private fun sendBinary(bytes: ByteArray) {
        ctx?.channel()?.takeIf { it.isActive }?.writeAndFlush(BinaryWebSocketFrame(Unpooled.wrappedBuffer(bytes)))
    }

    private fun sendError(message: String) {
        send(JsonObject().apply { addProperty("type", "error"); addProperty("message", message) })
    }

    fun closeSession(reason: String) {
        sendError(reason)
        ctx?.close()
    }

    private fun teardown() {
        bridge.sessions.remove(id)
        peer?.close()
        peer = null
        participant?.let { server.removeParticipant(it) }
        participant = null
        grant?.let { logger.info("Web session ${it.displayName} closed") }
        grant = null
    }
}
