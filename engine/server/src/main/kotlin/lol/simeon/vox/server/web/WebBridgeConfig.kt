package lol.simeon.vox.server.web

/** Settings for the browser bridge (HTTP/WebSocket signaling + WebRTC DataChannel). */
data class WebBridgeConfig(
    val enabled: Boolean = false,
    val bindAddress: String = "0.0.0.0",
    val port: Int = 24455,
    /** Host name/IP the web page should use to reach this server (and that ICE advertises). Empty = auto. */
    val publicHost: String = "",
    /** PEM files for HTTPS/WSS. Browsers need a secure context for microphone access except on localhost. */
    val tlsCertChainPem: String = "",
    val tlsPrivateKeyPem: String = "",
    /** STUN servers for the server-side ICE agent (helps behind NAT). Empty = host candidates only. */
    val stunServers: List<String> = emptyList(),
    /** UDP port range for WebRTC media/data (0 = any). Forward these when the server is behind NAT. */
    val udpPortMin: Int = 24460,
    val udpPortMax: Int = 24480,
    /** Serve the built-in developer test page at `/`. */
    val devPage: Boolean = true,
    /** Token lifetime for `/vox web` links. */
    val tokenTtlSeconds: Int = 300,
)
