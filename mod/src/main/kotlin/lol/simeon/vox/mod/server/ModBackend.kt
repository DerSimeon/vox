package lol.simeon.vox.mod.server

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.PermissionResolver
import lol.simeon.vox.api.VoxEvent
import lol.simeon.vox.api.VoxPermissions
import lol.simeon.vox.core.occlusion.BlockSampler
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.mod.VoxMod
import lol.simeon.vox.server.config.ServerSettings
import lol.simeon.vox.mod.net.ControlChannel
import lol.simeon.vox.server.Backend
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.permissions.Permission
import net.minecraft.server.permissions.Permissions
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Bridges the engine's [Backend] SPI to a Fabric/NeoForge dedicated or integrated server. */
class ModBackend(
    private val server: MinecraftServer,
    private val config: ServerSettings,
    private val dampening: BlockDampeningCache?,
) : Backend {
    /** participant -> player uuid; filled by [VoxServerHost] as players join. */
    val players = ConcurrentHashMap<ParticipantId, UUID>()
    val listeners = CopyOnWriteArrayList<(VoxEvent) -> Unit>()

    private val adminPermission: Permission? = when (config.adminPermissionLevel) {
        0 -> null
        1 -> Permissions.COMMANDS_MODERATOR
        2 -> Permissions.COMMANDS_GAMEMASTER
        3 -> Permissions.COMMANDS_ADMIN
        else -> Permissions.COMMANDS_OWNER
    }

    fun player(id: ParticipantId): ServerPlayer? = players[id]?.let { server.playerList.getPlayer(it) }

    fun isAdmin(player: ServerPlayer): Boolean = adminPermission?.let { player.permissions().hasPermission(it) } ?: true

    override fun sendControl(participant: ParticipantId, message: ControlMessage) {
        val player = player(participant) ?: return
        ControlChannel.sendToPlayer(player, message)
    }

    override val permissions: PermissionResolver = PermissionResolver { id, key ->
        val player = player(id) ?: return@PermissionResolver false
        resolve(player, key)
    }

    private fun resolve(player: ServerPlayer, key: String): Boolean = when {
        key == VoxPermissions.TALK || key == VoxPermissions.LISTEN || key == VoxPermissions.WHISPER -> true
        key == VoxPermissions.GROUP_CREATE || key == VoxPermissions.GROUP_JOIN || key == VoxPermissions.CALL -> true
        key.startsWith(VoxPermissions.CHANNEL_PREFIX) -> true
        key.startsWith("vox.") -> isAdmin(player)
        // Channel definitions may reference arbitrary keys; treat anything unknown as admin-only.
        else -> isAdmin(player)
    }

    override val blockSampler: BlockSampler? get() = dampening

    override val advertisedHost: String get() = config.advertisedHost

    override fun onEvent(event: VoxEvent) {
        for (l in listeners) {
            try {
                l(event)
            } catch (e: RuntimeException) {
                VoxMod.logger.error("Vox event listener failed", e)
            }
        }
    }
}
