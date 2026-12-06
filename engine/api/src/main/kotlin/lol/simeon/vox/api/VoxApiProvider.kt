package lol.simeon.vox.api

/**
 * Static access point for addons: `VoxApiProvider.get()`. Set by the host while a voice server runs
 * (Paper additionally registers the instance with the services manager).
 */
object VoxApiProvider {
    @Volatile
    var instance: VoxApi? = null

    val available: Boolean get() = instance != null

    fun get(): VoxApi = instance ?: error("Vox is not running")
}
