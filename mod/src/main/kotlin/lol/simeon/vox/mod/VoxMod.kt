package lol.simeon.vox.mod

import lol.simeon.vox.mod.server.VoxServerHost
import org.slf4j.Logger
import org.slf4j.LoggerFactory

/** Loader-independent entry: called from the Fabric and NeoForge initialisers. */
object VoxMod {
    const val MOD_ID = "vox"
    const val VERSION: String = /*$ mod_version {*/ "0.1.0" /*$}*/
    const val MINECRAFT: String = /*$ minecraft {*/ "26.2" /*$}*/

    val logger: Logger = LoggerFactory.getLogger(MOD_ID)

    fun init() {
        logger.info("Vox $VERSION for Minecraft $MINECRAFT initialising")
        VoxServerHost.register()
    }
}
