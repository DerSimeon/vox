package lol.simeon.vox.server.web

import java.io.IOException
import java.net.URI
import java.net.URL
import java.net.URLClassLoader
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.logging.Logger

/**
 * Brings the browser bridge to life without bloating every jar with 35 MB of WebRTC natives:
 *
 * 1. the `server-web` implementation jar (bundled as a resource by the host jar) is extracted to [libsDir],
 * 2. webrtc-java + the natives for this OS/arch are downloaded from Maven Central once, verified against
 *    SHA-256 hashes pinned in [PINNED_SHA256] (a compromised mirror cannot swap the natives),
 * 3. everything is loaded through a child-first class loader whose parent is the host's loader
 *    (engine, Netty and Gson come from the host; Kotlin inside the bridge jar is its own copy).
 *
 * Hosts only interact with [WebBridgeApi].
 */
class WebBridgeLoader(
    private val hostLoader: ClassLoader,
    private val libsDir: Path,
    private val logger: Logger = Logger.getLogger("vox"),
    private val http: HttpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build(),
) {
    companion object {
        const val WEBRTC_VERSION = "0.16.0"
        const val BRIDGE_RESOURCE = "/vox-web/vox-server-web.jar"
        const val BRIDGE_CLASS = "lol.simeon.vox.web.WebBridge"
        private const val MAVEN = "https://repo.maven.apache.org/maven2/dev/onvoid/webrtc/webrtc-java/$WEBRTC_VERSION/"
        private val CHILD_FIRST = listOf("lol.simeon.vox.web.", "dev.onvoid.", "kotlin.")

        /** SHA-256 of every webrtc-java artifact we download. Bumping [WEBRTC_VERSION] means updating these. */
        private val PINNED_SHA256 = mapOf(
            "webrtc-java-$WEBRTC_VERSION.jar" to "a2f785fa07ab89802ae0021adb2723535822ce2b5f35981c57bd1711c7fe9bf0",
            "webrtc-java-$WEBRTC_VERSION-windows-x86_64.jar" to "6ed60ef7c57fc6336e15566abcc779e652079760d7eb4074660551ed616be3ef",
            "webrtc-java-$WEBRTC_VERSION-macos-x86_64.jar" to "b9c0e8ec830921d7c4f948f4359d875f9a9c7fff912f54892e9c40bb21f64f2e",
            "webrtc-java-$WEBRTC_VERSION-macos-aarch64.jar" to "9913d5139c1e95d455227ca319c6891949516e9f370bcebfe9895d36cb4288bb",
            "webrtc-java-$WEBRTC_VERSION-linux-x86_64.jar" to "6e221287086201085db0a8925320a3e0c89742dfe3c1e5083aac480dd58d4862",
            "webrtc-java-$WEBRTC_VERSION-linux-aarch64.jar" to "5383a7c9239f8f91acdcd4c5340417fd7881eecd98964c63824c12e158d8714b",
        )

        /** webrtc-java classifier for the running platform, or null if unsupported. */
        fun platformClassifier(): String? {
            val os = System.getProperty("os.name").lowercase()
            val arch = System.getProperty("os.arch").lowercase()
            val cpu = when {
                arch.contains("aarch64") || arch.contains("arm64") -> "aarch64"
                arch.contains("64") -> "x86_64"
                else -> return null
            }
            return when {
                os.contains("win") -> if (cpu == "x86_64") "windows-x86_64" else null
                os.contains("mac") -> "macos-$cpu"
                os.contains("nux") || os.contains("nix") -> "linux-$cpu"
                else -> null
            }
        }
    }

    private var loader: URLClassLoader? = null

    /** Extracts, downloads (if needed) and instantiates the bridge. Blocking; call off the game thread. */
    @Throws(IOException::class)
    fun load(): WebBridgeApi {
        Files.createDirectories(libsDir)
        val classifier = platformClassifier() ?: throw IOException("WebRTC natives are not available for this platform")
        val bridgeJar = extractBridgeJar()
        val core = fetch("webrtc-java-$WEBRTC_VERSION.jar")
        val natives = fetch("webrtc-java-$WEBRTC_VERSION-$classifier.jar")
        val urls = arrayOf(bridgeJar.toUri().toURL(), core.toUri().toURL(), natives.toUri().toURL())
        val cl = ChildFirstLoader(urls, hostLoader)
        loader = cl
        return try {
            Class.forName(BRIDGE_CLASS, true, cl).getDeclaredConstructor().newInstance() as WebBridgeApi
        } catch (e: ReflectiveOperationException) {
            throw IOException("Cannot instantiate web bridge: $e", e)
        }
    }

    fun close() {
        loader?.close()
        loader = null
    }

    private fun extractBridgeJar(): Path {
        val target = libsDir.resolve("vox-server-web.jar")
        val resource = WebBridgeLoader::class.java.getResourceAsStream(BRIDGE_RESOURCE)
            ?: throw IOException("Bridge jar resource $BRIDGE_RESOURCE missing from host jar")
        resource.use { input ->
            val tmp = Files.createTempFile(libsDir, "vox-server-web", ".tmp")
            Files.copy(input, tmp, StandardCopyOption.REPLACE_EXISTING)
            if (!Files.exists(target) || Files.size(target) != Files.size(tmp) || sha256(target) != sha256(tmp)) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            } else {
                Files.delete(tmp)
            }
        }
        return target
    }

    private fun fetch(name: String): Path {
        val target = libsDir.resolve(name)
        val expected = PINNED_SHA256[name] ?: throw IOException("No pinned checksum for $name")
        if (Files.exists(target) && sha256(target) == expected) return target
        logger.info("Downloading $name for the Vox web bridge")
        val bytes = download(name)
        val actual = sha256(bytes)
        if (actual != expected) throw IOException("Checksum mismatch for $name: $actual != $expected")
        Files.write(target, bytes)
        return target
    }

    private fun download(name: String): ByteArray {
        val request = HttpRequest.newBuilder(URI.create(MAVEN + name)).GET().build()
        val response = try {
            http.send(request, HttpResponse.BodyHandlers.ofByteArray())
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Interrupted while downloading $name")
        }
        if (response.statusCode() != 200) throw IOException("HTTP ${response.statusCode()} downloading $name")
        return response.body()
    }

    private fun sha256(path: Path): String = sha256(Files.readAllBytes(path))

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Loads bridge/WebRTC/Kotlin classes from its own jars before asking the host. */
    private class ChildFirstLoader(urls: Array<URL>, parent: ClassLoader) : URLClassLoader(urls, parent) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            synchronized(getClassLoadingLock(name)) {
                findLoadedClass(name)?.let { return it }
                if (CHILD_FIRST.any { name.startsWith(it) }) {
                    try {
                        return findClass(name).also { if (resolve) resolveClass(it) }
                    } catch (e: ClassNotFoundException) {
                        // fall through to the parent
                    }
                }
                return super.loadClass(name, resolve)
            }
        }
    }
}
