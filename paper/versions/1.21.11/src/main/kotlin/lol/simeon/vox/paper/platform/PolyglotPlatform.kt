package lol.simeon.vox.paper.platform

import lol.simeon.polyglot.paper.PaperCommandManager
import lol.simeon.polyglot.paper.legacy.LegacyPaperPlatform
import org.bukkit.plugin.Plugin

/** Paper 1.21.11 (Java 21) command manager factory. */
object PolyglotPlatform {
    const val MINECRAFT = "1.21.11"

    fun createManager(plugin: Plugin): PaperCommandManager = LegacyPaperPlatform.createManager(plugin)
}
