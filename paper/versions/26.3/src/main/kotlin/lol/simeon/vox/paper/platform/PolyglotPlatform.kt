package lol.simeon.vox.paper.platform

import lol.simeon.polyglot.paper.PaperCommandManager
import lol.simeon.polyglot.paper.modern.ModernPaperPlatform
import org.bukkit.plugin.Plugin

/** Paper/Folia 26.3 (Java 25) command manager factory. */
object PolyglotPlatform {
    const val MINECRAFT = "26.3"

    fun createManager(plugin: Plugin): PaperCommandManager = ModernPaperPlatform.createManager(plugin)
}
