package lol.simeon.vox.core.audio

import java.util.ServiceLoader

/** Locates the best available [OpusCodecFactory]. */
object OpusCodecs {
    @Volatile
    private var override: OpusCodecFactory? = null

    /** Force a specific implementation (tests, config). */
    fun use(factory: OpusCodecFactory?) {
        override = factory
    }

    fun available(classLoader: ClassLoader = OpusCodecs::class.java.classLoader): List<OpusCodecFactory> =
        ServiceLoader.load(OpusCodecFactory::class.java, classLoader)
            .filter { it.available }
            .sortedByDescending { it.priority }

    fun best(classLoader: ClassLoader = OpusCodecs::class.java.classLoader): OpusCodecFactory =
        override ?: available(classLoader).firstOrNull()
            ?: error("No Opus codec implementation available on the classpath")
}
