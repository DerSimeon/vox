package lol.simeon.vox.paper

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.VoxApi
import lol.simeon.vox.api.VoxApiProvider
import lol.simeon.vox.api.VoxPermissions
import lol.simeon.vox.server.EngineVoxApi
import lol.simeon.vox.core.protocol.ControlCodec
import lol.simeon.vox.core.protocol.ProtocolException
import lol.simeon.vox.paper.platform.PolyglotPlatform
import lol.simeon.vox.server.UdpEndpoint
import lol.simeon.vox.server.VoiceServer
import lol.simeon.vox.server.config.ServerSettings
import lol.simeon.vox.server.config.ServerSettingsJson
import lol.simeon.vox.server.web.WebGrant
import lol.simeon.vox.server.web.WebHost
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.plugin.messaging.PluginMessageListener
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Vox for Paper/Folia: hosts the voice server for vanilla-server setups (players still need the client mod).
 * Every world access goes through the region/entity schedulers so the plugin is Folia-safe.
 */
class VoxPlugin : JavaPlugin(), Listener, PluginMessageListener {
    companion object {
        const val CHANNEL = "vox:ctrl"

        lateinit var instance: VoxPlugin
            private set
    }

    @Volatile
    var voice: VoiceServer? = null
        private set

    @Volatile
    var settings: ServerSettings = ServerSettings()
        private set

    lateinit var backend: PaperBackend
        private set

    private var udp: UdpEndpoint? = null

    @Volatile
    var web: WebHost? = null
        private set
    private var dampening: PaperDampeningCache? = null
    private val positions = PositionTracker(this)
    private val ids = ConcurrentHashMap<UUID, ParticipantId>()
    private var tickCounter = 0L

    fun participant(uuid: UUID): ParticipantId? = ids[uuid]

    override fun onEnable() {
        instance = this
        settings = ServerSettingsJson(logger).load(dataFolder.toPath())
        val engineConfig = settings.toEngine(pluginMeta.version)
        val cache = if (settings.occlusion.enabled) {
            val occ = settings.occlusion
            PaperDampeningCache(this, engineConfig.materials, occ.sampleHalfHeight, occ.chunkRefreshTicks, settings.maxDistance)
        } else {
            null
        }
        dampening = cache
        backend = PaperBackend(this, cache)
        val port = if (settings.port == 0) server.port else settings.port
        val voice = VoiceServer(engineConfig.copy(port = port), backend)
        try {
            udp = UdpEndpoint(voice, settings.bindAddress, port).start()
        } catch (e: java.io.IOException) {
            logger.severe("Could not bind voice UDP port $port: ${e.message}. Vox is disabled.")
            voice.stop()
            return
        }
        voice.start()
        this.voice = voice
        val api = EngineVoxApi(voice, pluginMeta.version)
        backend.listeners += api::dispatch
        VoxApiProvider.instance = api
        server.servicesManager.register(VoxApi::class.java, api, this, org.bukkit.plugin.ServicePriority.Normal)

        server.messenger.registerOutgoingPluginChannel(this, CHANNEL)
        server.messenger.registerIncomingPluginChannel(this, CHANNEL, this)
        server.pluginManager.registerEvents(this, this)
        server.asyncScheduler.runAtFixedRate(this, { tick() }, 50, 50, TimeUnit.MILLISECONDS)

        if (settings.web.enabled) {
            val host = WebHost(javaClass.classLoader, dataFolder.toPath().resolve("web-libs"), logger)
            web = host
            host.start(voice, settings.web)
        }

        val commands = PolyglotPlatform.createManager(this)
        commands.register(VoxCommand())
        commands.install()

        for (p in server.onlinePlayers) addPlayer(p)
        logger.info("Vox ${pluginMeta.version} (Paper ${PolyglotPlatform.MINECRAFT}) listening on UDP ${settings.bindAddress}:$port")
    }

    override fun onDisable() {
        val v = voice ?: return
        voice = null
        VoxApiProvider.instance = null
        server.servicesManager.unregisterAll(this)
        web?.stop()
        web = null
        udp?.close()
        udp = null
        v.stop()
        positions.clear()
        ids.clear()
        dampening?.clear()
        server.messenger.unregisterIncomingPluginChannel(this)
        server.messenger.unregisterOutgoingPluginChannel(this)
    }

    fun reloadSettings(): ServerSettings {
        settings = ServerSettingsJson(logger).load(dataFolder.toPath())
        voice?.let { v ->
            val fresh = settings.toEngine(pluginMeta.version)
            v.config.materials.replaceAll(fresh.materials.entries)
            v.config = fresh.copy(port = v.config.port, materials = v.config.materials)
            v.router.config = fresh.routing
            v.occlusion?.config = fresh.occlusion
        }
        return settings
    }

    private val webPermissionKeys = listOf(
        VoxPermissions.TALK, VoxPermissions.LISTEN, VoxPermissions.WHISPER, VoxPermissions.GROUP_JOIN, VoxPermissions.GLOBAL_TALK,
        VoxPermissions.ADMIN, VoxPermissions.ADMIN_SPECTATE, VoxPermissions.ADMIN_MUTE,
    )

    /** Web grant for a player (their Bukkit permissions) or the console (everything). */
    fun webGrant(player: Player?): WebGrant {
        val now = System.currentTimeMillis()
        if (player == null) return WebGrant(null, "console (web)", webPermissionKeys.toSet(), now)
        val granted = webPermissionKeys.filter { player.hasPermission(it) }.toSet()
        return WebGrant(player.uniqueId, "${player.name} (web)", granted, now)
    }

    // ---- players ------------------------------------------------------------------------------------------------

    private fun addPlayer(player: Player) {
        val v = voice ?: return
        if (ids.containsKey(player.uniqueId)) return
        val id = v.addPlayer(player.uniqueId, player.name)
        ids[player.uniqueId] = id
        backend.players[id] = player.uniqueId
        positions.track(player, id)
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onJoin(event: PlayerJoinEvent) = addPlayer(event.player)

    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(event: PlayerQuitEvent) {
        val id = ids.remove(event.player.uniqueId) ?: return
        positions.untrack(id)
        backend.players.remove(id)
        voice?.removeParticipant(id)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onBreak(event: BlockBreakEvent) {
        dampening?.invalidate(event.block.world.key.toString(), event.block.x, event.block.z)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPlace(event: BlockPlaceEvent) {
        dampening?.invalidate(event.block.world.key.toString(), event.block.x, event.block.z)
    }

    // ---- control channel -------------------------------------------------------------------------------------

    override fun onPluginMessageReceived(channel: String, player: Player, message: ByteArray) {
        if (channel != CHANNEL) return
        val id = ids[player.uniqueId] ?: return
        val decoded = try {
            ControlCodec.decode(message)
        } catch (e: ProtocolException) {
            logger.warning("Bad control message from ${player.name}: ${e.message}")
            return
        }
        voice?.handleControl(id, decoded)
    }

    // ---- periodic (async scheduler, every 50 ms) ----------------------------------------------------------------

    private fun tick() {
        val v = voice ?: return
        val poses = positions.snapshot()
        v.updatePositions(poses, tickCounter++)
        dampening?.tick(poses.values)
    }
}
