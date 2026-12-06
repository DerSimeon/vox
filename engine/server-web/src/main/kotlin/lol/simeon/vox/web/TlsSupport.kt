package lol.simeon.vox.web

import io.netty.handler.ssl.SslContext
import io.netty.handler.ssl.SslContextBuilder
import lol.simeon.vox.server.web.WebBridgeConfig
import java.io.File

/** Builds a Netty [SslContext] from the PEM paths in [WebBridgeConfig], or null for plain HTTP. */
object TlsSupport {
    fun fromConfig(config: WebBridgeConfig): SslContext? {
        if (config.tlsCertChainPem.isEmpty()) return null
        require(config.tlsPrivateKeyPem.isNotEmpty()) { "tlsPrivateKeyPem must be set together with tlsCertChainPem" }
        val chain = File(config.tlsCertChainPem)
        val key = File(config.tlsPrivateKeyPem)
        require(chain.isFile) { "TLS certificate chain not found: ${chain.absolutePath}" }
        require(key.isFile) { "TLS private key not found: ${key.absolutePath}" }
        return SslContextBuilder.forServer(chain, key).build()
    }
}
