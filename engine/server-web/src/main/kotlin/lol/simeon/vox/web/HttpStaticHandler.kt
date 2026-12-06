package lol.simeon.vox.web

import io.netty.buffer.Unpooled
import io.netty.channel.ChannelFutureListener
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.SimpleChannelInboundHandler
import io.netty.handler.codec.http.DefaultFullHttpResponse
import io.netty.handler.codec.http.FullHttpRequest
import io.netty.handler.codec.http.HttpHeaderNames
import io.netty.handler.codec.http.HttpResponseStatus
import io.netty.handler.codec.http.HttpUtil
import io.netty.handler.codec.http.HttpVersion
import lol.simeon.vox.server.web.WebBridgeConfig

/**
 * Serves the developer test page (and its script) from classpath resources; everything else 404s.
 * WebSocket upgrades on `/ws` are passed through to the WebSocket handler.
 */
class HttpStaticHandler(private val config: WebBridgeConfig) : SimpleChannelInboundHandler<FullHttpRequest>() {
    override fun channelRead0(ctx: ChannelHandlerContext, request: FullHttpRequest) {
        val path = request.uri().substringBefore('?')
        if (path == "/ws") {
            ctx.fireChannelRead(request.retain())
            return
        }
        val resource = when {
            !config.devPage -> null
            path == "/" || path == "/index.html" -> "/vox-web/index.html" to "text/html; charset=utf-8"
            path == "/vox.js" -> "/vox-web/vox.js" to "application/javascript; charset=utf-8"
            else -> null
        }
        val bytes = resource?.let { (name, _) -> HttpStaticHandler::class.java.getResourceAsStream(name)?.use { it.readAllBytes() } }
        val response = if (bytes == null) {
            DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.NOT_FOUND, Unpooled.copiedBuffer("not found", Charsets.UTF_8))
        } else {
            DefaultFullHttpResponse(HttpVersion.HTTP_1_1, HttpResponseStatus.OK, Unpooled.wrappedBuffer(bytes)).also {
                it.headers().set(HttpHeaderNames.CONTENT_TYPE, resource.second)
                it.headers().set(HttpHeaderNames.CACHE_CONTROL, "no-store")
            }
        }
        HttpUtil.setContentLength(response, response.content().readableBytes().toLong())
        ctx.writeAndFlush(response).addListener(ChannelFutureListener.CLOSE)
    }
}
