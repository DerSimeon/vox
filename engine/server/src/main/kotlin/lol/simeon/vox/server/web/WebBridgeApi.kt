package lol.simeon.vox.server.web

import lol.simeon.vox.server.VoiceServer

/**
 * Contract between a host and the browser bridge implementation (`server-web` module). The implementation
 * is loaded through [WebBridgeLoader] in an isolated class loader together with the WebRTC natives, so hosts
 * only ever talk to this interface.
 */
interface WebBridgeApi {
    /** Starts HTTP/WebSocket signaling. Throws on bind/TLS errors. */
    fun start(server: VoiceServer, config: WebBridgeConfig, tokens: WebTokenStore)

    fun stop()

    /** Base URL browsers should open, e.g. `https://play.example.org:24455`. */
    val publicUrl: String

    val sessionCount: Int

    /** Actual bound HTTP port (differs from the config when 0 was requested). */
    val port: Int
}
