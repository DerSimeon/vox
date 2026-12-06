package lol.simeon.vox.paper

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.PermissionResolver
import lol.simeon.vox.api.VoxEvent
import lol.simeon.vox.core.occlusion.BlockSampler
import lol.simeon.vox.core.protocol.ControlCodec
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.server.Backend
import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Engine [Backend] on top of Bukkit: plugin messaging for control, Bukkit permissions, region-safe world access. */
class PaperBackend(private val plugin: VoxPlugin, private val dampening: PaperDampeningCache?) : Backend {
    val players = ConcurrentHashMap<ParticipantId, UUID>()
    val listeners = CopyOnWriteArrayList<(VoxEvent) -> Unit>()

    fun player(id: ParticipantId): Player? = players[id]?.let { plugin.server.getPlayer(it) }

    override fun sendControl(participant: ParticipantId, message: ControlMessage) {
        val player = player(participant) ?: return
        val bytes = ControlCodec.encode(message)
        // Folia: packets must be sent from the player's region thread.
        player.scheduler.run(plugin, { _ -> player.sendPluginMessage(plugin, VoxPlugin.CHANNEL, bytes) }, null)
    }

    override val permissions: PermissionResolver = PermissionResolver { id, key ->
        player(id)?.hasPermission(key) ?: false
    }

    override val blockSampler: BlockSampler? get() = dampening

    override val advertisedHost: String get() = plugin.settings.advertisedHost

    override fun onEvent(event: VoxEvent) {
        for (l in listeners) {
            try {
                l(event)
            } catch (e: RuntimeException) {
                plugin.logger.warning("Vox event listener failed: $e")
            }
        }
    }
}
