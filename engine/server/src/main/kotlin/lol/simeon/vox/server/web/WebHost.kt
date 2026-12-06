package lol.simeon.vox.server.web

import lol.simeon.vox.server.VoiceServer
import java.nio.file.Path
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Host-side lifecycle of the browser bridge: loads it (downloading natives on first use) on a background
 * thread, hands out tokens for `/vox web`, and stops it with the voice server.
 */
class WebHost(
    private val hostLoader: ClassLoader,
    private val libsDir: Path,
    private val logger: Logger = Logger.getLogger("vox"),
) {
    @Volatile
    var bridge: WebBridgeApi? = null
        private set

    @Volatile
    var lastError: String? = null
        private set

    private var loader: WebBridgeLoader? = null
    private var tokens: WebTokenStore? = null

    val running: Boolean get() = bridge != null

    /** Starts asynchronously; [onReady] runs on the loader thread once the bridge listens (or fails). */
    fun start(server: VoiceServer, config: WebBridgeConfig, onReady: (WebBridgeApi?) -> Unit = {}) {
        if (!config.enabled) return
        val store = WebTokenStore(config.tokenTtlSeconds * 1000L)
        tokens = store
        Thread({
            try {
                val l = WebBridgeLoader(hostLoader, libsDir, logger)
                loader = l
                val b = l.load()
                b.start(server, config, store)
                bridge = b
                lastError = null
                logger.info("Vox web bridge ready at ${b.publicUrl}")
                onReady(b)
            } catch (e: Exception) {
                lastError = e.message ?: e.toString()
                logger.log(Level.SEVERE, "Vox web bridge failed to start: $lastError")
                onReady(null)
            }
        }, "vox-web-loader").apply { isDaemon = true }.start()
    }

    /** @return the full URL to hand to the player, or null if the bridge is not running. */
    fun issueLink(grant: WebGrant): String? {
        val b = bridge ?: return null
        val token = tokens?.issue(grant) ?: return null
        return "${b.publicUrl}/#token=$token"
    }

    fun stop() {
        bridge?.let { runCatching { it.stop() }.onFailure { e -> logger.warning("web bridge stop: $e") } }
        bridge = null
        tokens?.revokeAll()
        tokens = null
        loader?.close()
        loader = null
    }
}
