package lol.simeon.vox.paper

import lol.simeon.polyglot.annotation.Command
import lol.simeon.polyglot.annotation.Default
import lol.simeon.polyglot.annotation.Permission
import lol.simeon.polyglot.annotation.Range
import lol.simeon.polyglot.paper.PaperSender
import lol.simeon.vox.server.config.ServerSettingsJson
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.entity.Player

/** `/vox ...` on Paper, declared with Polyglot annotations. */
@Command(name = "vox", description = "Vox voice chat administration")
@Permission("vox.admin")
class VoxCommand {
    private val plugin get() = VoxPlugin.instance

    @Default
    fun overview(sender: PaperSender) = sender.reply("/vox status | reload | mute <player> | unmute <player> | occlusion list|set")

    @Command(name = "status")
    fun status(sender: PaperSender) {
        val voice = plugin.voice ?: return sender.fail("Voice server is not running")
        val participants = voice.participants.snapshot.values
        val connected = participants.count { voice.isConnected(it.id) }
        val talking = participants.count { voice.isTalking(it.id) }
        val s = plugin.settings
        sender.reply(
            "Vox ${plugin.pluginMeta.version}: ${participants.size} participants, $connected connected, $talking talking. " +
                "Port ${voice.config.port}, range ${s.maxDistance}, occlusion ${if (s.occlusion.enabled) "on" else "off"}, " +
                "groups ${voice.groups.allGroups.size}, rejected packets ${voice.rejectedPackets.get()}",
        )
    }

    @Command(name = "reload")
    fun reload(sender: PaperSender) {
        plugin.reloadSettings()
        sender.reply("Vox config reloaded (port/bind changes need a restart)")
    }

    @Command(name = "web", description = "Get a one-time link for the browser voice client")
    fun web(sender: PaperSender) {
        val host = plugin.web ?: return sender.fail("Web bridge is disabled (web.enabled in vox-server.json)")
        val link = host.issueLink(plugin.webGrant(sender.player))
            ?: return sender.fail("Web bridge is not running: ${host.lastError ?: "still starting"}")
        sender.bukkitSender.sendMessage(
            Component.text("[Vox] Open within ${plugin.settings.web.tokenTtlSeconds}s (single use): ", NamedTextColor.GRAY)
                .append(Component.text(link, NamedTextColor.AQUA).clickEvent(ClickEvent.openUrl(link))),
        )
    }

    @Command(name = "mute")
    fun mute(sender: PaperSender, target: Player) = setMuted(sender, target, true)

    @Command(name = "unmute")
    fun unmute(sender: PaperSender, target: Player) = setMuted(sender, target, false)

    private fun setMuted(sender: PaperSender, target: Player, muted: Boolean) {
        val voice = plugin.voice ?: return sender.fail("Voice server is not running")
        val id = plugin.participant(target.uniqueId) ?: return sender.fail("${target.name} has no voice participant")
        val by = sender.player?.let { plugin.participant(it.uniqueId) }
        voice.setMuted(id, muted, by)
        sender.reply("${target.name} ${if (muted) "muted" else "unmuted"}")
    }

    @Command(name = "occlusion", description = "Block dampening table")
    object Occlusion {
        private val plugin get() = VoxPlugin.instance

        @Command(name = "list")
        fun list(sender: PaperSender) {
            val voice = plugin.voice ?: return sender.fail("Voice server is not running")
            sender.reply("Solid default: ${voice.config.materials.solidDefault}")
            for ((k, v) in voice.config.materials.entries.entries.sortedBy { it.key }) sender.reply("  $k = $v")
        }

        @Command(name = "set")
        fun set(sender: PaperSender, block: Material, @Range(min = 0.0, max = 1.0) dampening: Float) {
            val voice = plugin.voice ?: return sender.fail("Voice server is not running")
            val id = block.key.toString()
            voice.config.materials.set(id, dampening)
            val s = plugin.settings
            val updated = s.copy(occlusion = s.occlusion.copy(materials = s.occlusion.materials + (id to dampening)))
            ServerSettingsJson(plugin.logger).save(plugin.dataFolder.toPath(), updated)
            plugin.reloadSettings()
            sender.reply("$id dampening = $dampening (chunks re-sample within a few seconds)")
        }
    }
}

private fun PaperSender.reply(text: String) = bukkitSender.sendMessage(Component.text("[Vox] $text", NamedTextColor.GRAY))
private fun PaperSender.fail(text: String) = bukkitSender.sendMessage(Component.text("[Vox] $text", NamedTextColor.RED))
