package lol.simeon.vox.mod.server

import dev.architectury.event.EventResult
import dev.architectury.event.events.common.BlockEvent
import dev.architectury.event.events.common.CommandRegistrationEvent
import dev.architectury.event.events.common.LifecycleEvent
import dev.architectury.event.events.common.PlayerEvent
import dev.architectury.event.events.common.TickEvent
import dev.architectury.platform.Platform
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose
import lol.simeon.vox.mod.VoxMod
import lol.simeon.vox.server.config.ServerSettingsJson
import lol.simeon.vox.server.config.ServerSettings
import lol.simeon.vox.mod.net.ControlChannel
import lol.simeon.vox.server.UdpEndpoint
import lol.simeon.vox.api.VoxApiProvider
import lol.simeon.vox.api.VoxPermissions
import lol.simeon.vox.server.EngineVoxApi
import lol.simeon.vox.server.VoiceServer
import lol.simeon.vox.server.web.WebGrant
import lol.simeon.vox.server.web.WebHost
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.Level
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Owns the voice server for the lifetime of a Minecraft server (dedicated or integrated). */
object VoxServerHost {
    @Volatile
    var voice: VoiceServer? = null
        private set

    @Volatile
    var backend: ModBackend? = null
        private set

    @Volatile
    var config: ServerSettings = ServerSettings()
        private set

    private var udp: UdpEndpoint? = null

    @Volatile
    var web: WebHost? = null
        private set
    private var dampening: BlockDampeningCache? = null
    private val ids = ConcurrentHashMap<UUID, ParticipantId>()

    fun participant(uuid: UUID): ParticipantId? = ids[uuid]

    fun register() {
        LifecycleEvent.SERVER_STARTED.register { start(it) }
        LifecycleEvent.SERVER_STOPPING.register { stop() }
        PlayerEvent.PLAYER_JOIN.register { onJoin(it) }
        PlayerEvent.PLAYER_QUIT.register { onQuit(it) }
        TickEvent.SERVER_POST.register { onTick(it) }
        CommandRegistrationEvent.EVENT.register { dispatcher, _, _ -> VoxCommands.register(dispatcher) }
        ControlChannel.serverReceiver = { player, message ->
            ids[player.uuid]?.let { id -> voice?.handleControl(id, message) }
        }
        registerBlockEvents()
    }

    private fun registerBlockEvents() {
        //? if <26 {
        /*BlockEvent.BREAK.register { level, pos, _, _, _ -> invalidate(level, pos.x, pos.z) }
        *///?} else {
        BlockEvent.BREAK.register { level, pos, _, _ -> invalidate(level, pos.x, pos.z) }
        //?}
        BlockEvent.PLACE.register { level, pos, _, _ -> invalidate(level, pos.x, pos.z) }
    }

    private fun invalidate(level: Level, x: Int, z: Int): EventResult {
        dampening?.invalidate(level.dimension().identifier().toString(), x, z)
        return EventResult.pass()
    }

    fun reloadConfig(): ServerSettings {
        config = ServerSettingsJson().load(Platform.getConfigFolder())
        voice?.let { v ->
            val fresh = config.toEngine(VoxMod.VERSION)
            // keep the MaterialTable instance: the dampening cache samples through it
            v.config.materials.replaceAll(fresh.materials.entries)
            v.config = fresh.copy(port = v.config.port, materials = v.config.materials)
            v.router.config = fresh.routing
            v.occlusion?.config = fresh.occlusion
        }
        return config
    }

    private fun start(server: MinecraftServer) {
        stop()
        config = ServerSettingsJson().load(Platform.getConfigFolder())
        val engineConfig = config.toEngine(VoxMod.VERSION)
        val cache = if (config.occlusion.enabled) {
            val occ = config.occlusion
            BlockDampeningCache(engineConfig.materials, occ.sampleHalfHeight, occ.chunkRefreshTicks, config.maxDistance)
        } else {
            null
        }
        dampening = cache
        val backend = ModBackend(server, config, cache)
        this.backend = backend
        val port = if (config.port == 0) server.port else config.port
        val voice = VoiceServer(engineConfig.copy(port = port), backend)
        try {
            udp = UdpEndpoint(voice, config.bindAddress, port).start()
        } catch (e: java.io.IOException) {
            VoxMod.logger.error("Could not bind voice UDP port $port: ${e.message}. Voice chat is disabled.")
            voice.stop()
            return
        }
        voice.start()
        this.voice = voice
        val api = EngineVoxApi(voice, VoxMod.VERSION)
        backend.listeners += api::dispatch
        VoxApiProvider.instance = api
        VoxMod.logger.info("Voice server listening on UDP ${config.bindAddress}:$port")
        if (config.web.enabled) {
            val host = WebHost(VoxServerHost::class.java.classLoader, Platform.getConfigFolder().resolve("vox-web-libs"))
            web = host
            host.start(voice, config.web)
        }
        // Players already online (integrated server host, /reload) get registered too.
        for (p in server.playerList.players) onJoin(p)
    }

    private fun stop() {
        val v = voice ?: return
        voice = null
        VoxApiProvider.instance = null
        web?.stop()
        web = null
        udp?.close()
        udp = null
        v.stop()
        ids.clear()
        dampening?.clear()
        backend = null
        VoxMod.logger.info("Voice server stopped")
    }

    private val webPermissionKeys = listOf(
        VoxPermissions.TALK, VoxPermissions.LISTEN, VoxPermissions.WHISPER, VoxPermissions.GROUP_JOIN, VoxPermissions.GLOBAL_TALK,
        VoxPermissions.ADMIN, VoxPermissions.ADMIN_SPECTATE, VoxPermissions.ADMIN_MUTE,
    )

    /** Snapshot of the permissions a web session opened by [player] inherits. */
    fun webGrant(player: ServerPlayer): WebGrant {
        val id = ids[player.uuid]
        val granted = webPermissionKeys.filter { key -> id?.let { voice?.hasPermission(it, key) } ?: false }.toSet()
        return WebGrant(player.uuid, "${player.scoreboardName} (web)", granted, System.currentTimeMillis())
    }

    fun consoleWebGrant(): WebGrant = WebGrant(null, "console (web)", webPermissionKeys.toSet(), System.currentTimeMillis())

    private fun onJoin(player: ServerPlayer) {
        val v = voice ?: return
        if (ids.containsKey(player.uuid)) return
        val id = v.addPlayer(player.uuid, player.scoreboardName)
        ids[player.uuid] = id
        backend?.players?.put(id, player.uuid)
    }

    private fun onQuit(player: ServerPlayer) {
        val id = ids.remove(player.uuid) ?: return
        backend?.players?.remove(id)
        voice?.removeParticipant(id)
    }

    private fun onTick(server: MinecraftServer) {
        val v = voice ?: return
        val poses = HashMap<ParticipantId, Pose>(ids.size * 2)
        for (player in server.playerList.players) {
            val id = ids[player.uuid] ?: continue
            if (!player.isAlive) continue
            val eye = player.getEyePosition()
            poses[id] = Pose(player.level().dimension().identifier().toString(), eye.x, eye.y, eye.z, player.yRot, player.xRot)
        }
        v.updatePositions(poses, server.tickCount.toLong())
        dampening?.tick(server)
    }
}
