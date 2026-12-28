package lol.simeon.vox.server

import lol.simeon.vox.api.AudioSource
import lol.simeon.vox.api.Identity
import lol.simeon.vox.api.MicrophoneFrame
import lol.simeon.vox.api.MicrophoneHandler
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.PermissionResolver
import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoiceCategory
import lol.simeon.vox.api.VoxEvent
import lol.simeon.vox.api.VoxPermissions
import lol.simeon.vox.core.groups.GroupManager
import lol.simeon.vox.core.occlusion.OcclusionService
import lol.simeon.vox.core.protocol.CategoryInfo
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.protocol.PacketCodec
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.core.protocol.ProtocolException
import lol.simeon.vox.core.protocol.VoiceFlags
import lol.simeon.vox.core.protocol.VoicePacket
import lol.simeon.vox.core.protocol.VoiceSettings
import lol.simeon.vox.core.routing.OcclusionProvider
import lol.simeon.vox.core.routing.ParticipantRegistry
import lol.simeon.vox.core.routing.ParticipantState
import lol.simeon.vox.core.routing.Router
import lol.simeon.vox.core.routing.VolumeTable
import lol.simeon.vox.core.routing.WorldSnapshot
import lol.simeon.vox.core.session.SessionCodec
import lol.simeon.vox.core.transport.Clock
import lol.simeon.vox.core.transport.PacketSink
import lol.simeon.vox.core.crypto.SessionCipher
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * The voice server: owns participants, sessions, groups and routing. Platform-independent; the host
 * plugs in a [Backend] for control messages/permissions/world access and a transport that feeds
 * [onDatagram]. All state changes run on the [VoiceExecutor]; public methods are safe to call from any thread.
 */
class VoiceServer(
    @Volatile var config: VoiceServerConfig,
    val backend: Backend,
    private val executor: VoiceExecutor = VoiceExecutor.Threaded(),
    private val clock: Clock = Clock.SYSTEM,
) {
    val participants = ParticipantRegistry()
    val groups = GroupManager(config.channels)
    val volumes = VolumeTable()
    val occlusion: OcclusionService? = backend.blockSampler?.let { OcclusionService(config.occlusion, it) { clock.millis() } }
    val router = Router(config.routing, groups, volumes, occlusion ?: OcclusionProvider.NONE)

    @Volatile
    var snapshot: WorldSnapshot = WorldSnapshot.empty(config.routing.maxDistance)
        private set

    private val sessions = HashMap<ParticipantId, VoiceSession>()
    // Concurrent: written on the voice thread, read by transports in onDatagram to drop strangers early.
    private val sessionsById = ConcurrentHashMap<Int, VoiceSession>()
    private val controlSinks = ConcurrentHashMap<ParticipantId, ControlSink>()
    private val permissionOverrides = ConcurrentHashMap<ParticipantId, PermissionResolver>()
    private val sources = HashMap<ParticipantId, SourceState>()
    /** Addon streams and their next frame sequence. Voice thread only. */
    private val streams = HashMap<ParticipantId, Int>()
    private val micHandlers = java.util.concurrent.CopyOnWriteArrayList<PrioritizedHandler>()
    private val customCategories = ConcurrentHashMap<String, CategoryInfo>()
    private val random = SecureRandom()
    private val control = ControlHandler(this)
    internal val calls = CallManager(this) { clock.millis() }

    private var tickHandle: AutoCloseable? = null
    private var sourceHandle: AutoCloseable? = null

    val rejectedPackets = AtomicLong()

    private class SourceState(val source: AudioSource, var sequence: Int = 0)
    private class PrioritizedHandler(val handler: MicrophoneHandler, val priority: Int)

    // ---- lifecycle -----------------------------------------------------------------------------------------

    fun start() {
        tickHandle = executor.schedule(TICK_MS) { tick() }
        sourceHandle = executor.schedule(Protocol.FRAME_MS.toLong()) { tickSources() }
    }

    fun stop() {
        tickHandle?.close()
        sourceHandle?.close()
        executor.execute {
            for (s in sessions.values) s.send(s.codec.encode(VoicePacket.Bye(lol.simeon.vox.core.protocol.ByeReason.SERVER_STOPPING)))
            sessions.clear()
            sessionsById.clear()
        }
        executor.shutdown()
    }

    /** Runs [task] on the voice thread. */
    fun execute(task: Runnable) = executor.execute(task)

    /** Runs [task] on the voice thread and waits for its result (bounded wait; never call from the voice thread itself). */
    fun <T> call(task: () -> T): T {
        val future = java.util.concurrent.CompletableFuture<T>()
        executor.execute {
            try {
                future.complete(task())
            } catch (e: RuntimeException) {
                future.completeExceptionally(e)
            }
        }
        return future.get(CALL_TIMEOUT_S, java.util.concurrent.TimeUnit.SECONDS)
    }

    /** Control message handling without the executor hop; only valid inside [call] / [execute]. */
    internal fun handleControlNow(id: ParticipantId, message: ControlMessage) = control.handle(id, message)

    // ---- participants (callable from the game thread) ---------------------------------------------------------

    /** Registers a player. No voice session exists until the client sends [ControlMessage.ClientHello]. */
    fun addPlayer(uuid: UUID, name: String): ParticipantId = addParticipant(Identity.Player(uuid, name))

    fun addWebUser(name: String, linkedPlayer: UUID?, permissions: PermissionResolver, control: ControlSink): ParticipantId {
        val id = addParticipant(Identity.WebUser(name, linkedPlayer))
        permissionOverrides[id] = permissions
        controlSinks[id] = control
        executor.execute { backend.onEvent(VoxEvent.WebSessionOpened(id, Identity.WebUser(name, linkedPlayer))) }
        return id
    }

    private fun addParticipant(identity: Identity, category: VoiceCategory? = null): ParticipantId {
        val id = synchronized(participants) {
            val id = participants.allocateId()
            participants.add(ParticipantState(id, identity, category = category))
            id
        }
        executor.execute {
            backend.onEvent(VoxEvent.ParticipantJoined(id, identity))
            control.broadcastParticipant(id)
        }
        return id
    }

    fun removeParticipant(id: ParticipantId) {
        executor.execute {
            calls.end(id)
            val state = synchronized(participants) { participants.remove(id) } ?: return@execute
            sessions.remove(id)?.let { s ->
                sessionsById.remove(s.sessionId)
                s.send(s.codec.encode(VoicePacket.Bye(lol.simeon.vox.core.protocol.ByeReason.NORMAL)))
            }
            controlSinks.remove(id)
            permissionOverrides.remove(id)
            sources.remove(id)
            streams.remove(id)
            val left = groups.forget(id)
            volumes.forget(id)
            occlusion?.forget(id)
            for (p in participants.snapshot.values) {
                if (p.spectating == id) participants.update(p.id) { it.copy(spectating = null) }
            }
            control.broadcast(ControlMessage.ParticipantRemoved(id))
            left?.let { control.broadcastGroup(it.id) }
            backend.onEvent(VoxEvent.ParticipantLeft(id, state.identity))
        }
    }

    fun participant(uuid: UUID): ParticipantId? =
        participants.find { (it.identity as? Identity.Player)?.uuid == uuid }?.id

    fun registerAudioSource(source: AudioSource): ParticipantId {
        val id = addParticipant(Identity.Source(source.name), source.category)
        executor.execute {
            sources[id] = SourceState(source)
            participants.update(id) { it.copy(virtualPose = source.pose, maxDistance = source.maxDistance) }
        }
        return id
    }

    // ---- addon streams and categories --------------------------------------------------------------------

    fun registerCategory(name: String, displayName: String): VoiceCategory {
        val info = synchronized(customCategories) {
            customCategories[name] ?: run {
                val id = VoiceCategory.FIRST_CUSTOM + customCategories.size
                require(id <= VoiceCategory.MAX_ID) { "Too many voice categories" }
                CategoryInfo(id, name, displayName).also { customCategories[name] = it }
            }
        }
        executor.execute { control.broadcast(categoryList()) }
        return VoiceCategory(info.id, info.name)
    }

    internal fun categoryList() = ControlMessage.CategoryList(
        VoiceCategory.BUILT_IN.map { CategoryInfo(it.id, it.name, it.name) } + customCategories.values.sortedBy { it.id },
    )

    fun createStream(name: String, category: VoiceCategory): ParticipantId {
        val id = addParticipant(Identity.Source(name), category)
        executor.execute { if (participants[id] != null) streams[id] = 0 }
        return id
    }

    /** Non-positional frame from [stream] to exactly [listeners]. */
    fun sendFrame(stream: ParticipantId, opus: ByteArray, listeners: Collection<ParticipantId>) {
        val targets = listeners.toList()
        executor.execute {
            val state = participants[stream] ?: return@execute
            val sequence = nextStreamSequence(stream) ?: return@execute
            val all = participants.snapshot
            val category = state.category ?: VoiceCategory.GLOBAL
            fun deliver(listener: ParticipantId, category: VoiceCategory) {
                if (listener == stream || all[listener]?.deafened != false) return
                val gain = volumes[listener, stream]
                if (gain < config.routing.minAudibleGain) return
                val s = sessions[listener] ?: return
                if (s.connected) s.send(s.codec.encode(VoicePacket.VoiceDown(stream, sequence, category, false, gain, 0f, 0f, 0f, opus)))
            }
            val targetSet = targets.toSet()
            for (listener in targetSet) deliver(listener, category)
            // Spectators hear what their target hears, streams included.
            for (p in all.values) {
                if (p.spectating in targetSet && p.id !in targetSet) deliver(p.id, VoiceCategory.SPECTATE)
            }
        }
    }

    /** Frame from [stream] heard like a speaker standing at [pose]. */
    fun sendFrame(stream: ParticipantId, opus: ByteArray, pose: Pose, maxDistance: Double?) {
        executor.execute {
            val sequence = nextStreamSequence(stream) ?: return@execute
            participants.update(stream) { it.copy(virtualPose = pose, maxDistance = maxDistance) } ?: return@execute
            route(stream, VoicePacket.VoiceUp(sequence, 0, opus))
        }
    }

    private fun nextStreamSequence(stream: ParticipantId): Int? {
        val seq = streams[stream] ?: return null
        streams[stream] = seq + 1
        return seq
    }

    // ---- microphone pipeline ------------------------------------------------------------------------------

    fun addMicrophoneHandler(handler: MicrophoneHandler, priority: Int) {
        synchronized(micHandlers) {
            val at = micHandlers.indexOfFirst { it.priority < priority }.let { if (it < 0) micHandlers.size else it }
            micHandlers.add(at, PrioritizedHandler(handler, priority))
        }
    }

    fun removeMicrophoneHandler(handler: MicrophoneHandler) {
        synchronized(micHandlers) { micHandlers.removeIf { it.handler === handler } }
    }

    /** Runs the handler chain; returns null if a handler cancelled the frame. */
    private fun runMicrophoneHandlers(speaker: ParticipantId, packet: VoicePacket.VoiceUp): MicrophoneFrame? {
        val frame = MicrophoneFrame(speaker, packet.sequence, packet.whisper, packet.opus)
        for (h in micHandlers) {
            try {
                h.handler.handle(frame)
            } catch (e: RuntimeException) {
                // one misbehaving addon must not stop voice for everyone
            }
            if (frame.cancelled) return null
        }
        return frame
    }

    // ---- positions --------------------------------------------------------------------------------------------

    /** Called every game tick with the eye position of every player that has a participant. */
    fun updatePositions(poses: Map<ParticipantId, Pose>, tick: Long) {
        val merged = HashMap<ParticipantId, Pose>(poses.size + 8)
        merged.putAll(poses)
        for (p in participants.snapshot.values) {
            val vp = p.virtualPose ?: continue
            if (p.id !in merged) merged[p.id] = vp
        }
        snapshot = WorldSnapshot(merged, tick, config.routing.maxDistance)
    }

    // ---- control ------------------------------------------------------------------------------------------------

    /** Reliable message from a participant (game connection or WebSocket). */
    fun handleControl(id: ParticipantId, message: ControlMessage) {
        executor.execute { control.handle(id, message) }
    }

    internal fun sendControl(id: ParticipantId, message: ControlMessage) {
        val sink = controlSinks[id]
        if (sink != null) sink.send(message) else backend.sendControl(id, message)
    }

    fun hasPermission(id: ParticipantId, permission: String): Boolean =
        permissionOverrides[id]?.has(id, permission) ?: backend.permissions.has(id, permission)

    /** Server-side mute. */
    fun setMuted(id: ParticipantId, muted: Boolean, by: ParticipantId? = null) {
        executor.execute {
            val state = participants.update(id) { it.copy(muted = muted) } ?: return@execute
            backend.onEvent(VoxEvent.MuteChanged(id, muted, by))
            control.broadcastParticipant(state.id)
            control.sendSelfState(id)
        }
    }

    fun updateState(id: ParticipantId, update: (ParticipantState) -> ParticipantState) {
        executor.execute { participants.update(id, update) }
    }

    // ---- sessions -----------------------------------------------------------------------------------------------

    /** Creates (or replaces) the voice session of a participant and returns the info the client needs. */
    internal fun openSession(id: ParticipantId): ControlMessage.ServerInfo {
        sessions.remove(id)?.let { sessionsById.remove(it.sessionId) }
        var sessionId: Int
        do { sessionId = random.nextInt() } while (sessionId == 0 || sessionsById.containsKey(sessionId))
        val session = VoiceSession(id, sessionId, SessionCipher.randomKey(), clock.millis())
        sessions[id] = session
        sessionsById[sessionId] = session
        return ControlMessage.ServerInfo(
            sessionId = sessionId,
            secret = session.key,
            voiceHost = backend.advertisedHost,
            voicePort = config.port,
            participantId = id,
            settings = VoiceSettings(
                maxDistance = config.routing.maxDistance.toFloat(),
                whisperDistance = config.routing.whisperDistance.toFloat(),
                keepaliveMs = config.keepaliveMs,
                timeoutMs = config.timeoutMs,
                groupsEnabled = config.routing.groupsEnabled,
                occlusionEnabled = occlusion != null && config.occlusion.enabled,
                showSpeakers = config.showSpeakers,
            ),
            serverVersion = config.serverVersion,
        )
    }

    internal fun session(id: ParticipantId): VoiceSession? = sessions[id]
    internal fun connectedParticipants(): List<ParticipantId> = sessions.keys.toList()
    fun isConnected(id: ParticipantId): Boolean = sessions[id]?.connected == true
    fun isTalking(id: ParticipantId): Boolean = sessions[id]?.talking == true

    // ---- datagrams --------------------------------------------------------------------------------------------

    /**
     * Entry point for every transport. [data] must stay valid until the call returns (it is copied).
     * [replyTo] is remembered as the peer's sink once the packet authenticates.
     */
    fun onDatagram(data: ByteBuffer, replyTo: PacketSink) {
        val header = PacketCodec.peekHeader(data) ?: run { rejectedPackets.incrementAndGet(); return }
        // Reject unknown sessions on the transport thread: never copy or queue unauthenticated floods.
        if (!sessionsById.containsKey(header.sessionId)) { rejectedPackets.incrementAndGet(); return }
        val copy = ByteBuffer.wrap(ByteArray(data.remaining()).also { data.duplicate().get(it) })
        executor.execute { handleDatagram(copy, header, replyTo) }
    }

    private fun handleDatagram(data: ByteBuffer, header: lol.simeon.vox.core.protocol.PacketHeader, replyTo: PacketSink) {
        val session = sessionsById[header.sessionId] ?: run { rejectedPackets.incrementAndGet(); return }
        val decoded = try {
            session.codec.decode(data, header)
        } catch (e: ProtocolException) {
            rejectedPackets.incrementAndGet()
            return
        }
        val now = clock.millis()
        session.lastReceivedAt = now
        val wasConnected = session.connected
        session.sink = replyTo
        when (val p = decoded.packet) {
            is VoicePacket.Hello -> {
                session.send(session.codec.encode(VoicePacket.HelloAck(now)))
                if (!wasConnected) control.sendSelfState(session.participant)
            }
            is VoicePacket.Ping -> session.send(session.codec.encode(VoicePacket.Pong(p.clientTime, now)))
            is VoicePacket.Pong -> session.rttMs = (now - p.clientTime).toInt()
            is VoicePacket.VoiceUp -> handleVoice(session, p, now)
            is VoicePacket.Bye -> session.sink = null
            VoicePacket.Keepalive, is VoicePacket.HelloAck, is VoicePacket.VoiceDown -> Unit
        }
    }

    private fun handleVoice(session: VoiceSession, packet: VoicePacket.VoiceUp, now: Long) {
        val id = session.participant
        if (!hasPermission(id, VoxPermissions.TALK)) return
        var frame = packet
        if (frame.whisper && !hasPermission(id, VoxPermissions.WHISPER)) {
            frame = VoicePacket.VoiceUp(frame.sequence, frame.flags and VoiceFlags.WHISPER.inv(), frame.opus)
        }
        val handled = runMicrophoneHandlers(id, frame) ?: return
        if (handled.opus !== frame.opus) frame = VoicePacket.VoiceUp(frame.sequence, frame.flags, handled.opus)
        session.lastVoiceAt = now
        if (!session.talking) {
            session.talking = true
            backend.onEvent(VoxEvent.TalkStarted(id))
        }
        backend.onEvent(VoxEvent.VoiceFrame(id, frame.sequence, frame.opus, frame.whisper))
        route(id, frame, maxDistance = handled.maxDistance)
    }

    private fun route(speaker: ParticipantId, frame: VoicePacket.VoiceUp, maxDistance: Double? = null) {
        for (d in router.route(speaker, frame, snapshot, participants.snapshot, maxDistance)) {
            val s = sessions[d.listener] ?: continue
            if (s.connected) s.send(s.codec.encode(d.packet))
        }
    }

    // ---- periodic ---------------------------------------------------------------------------------------------

    /** Timeouts and talk-state bookkeeping. Runs every [TICK_MS] on the voice thread; tests call it directly. */
    fun tick() {
        val now = clock.millis()
        val cfg = config
        for (s in sessions.values) {
            if (s.connected && now - s.lastReceivedAt > cfg.timeoutMs) {
                s.sink = null
                s.talking = false
                backend.onEvent(VoxEvent.TalkStopped(s.participant))
                sendControl(s.participant, ControlMessage.Notice(lol.simeon.vox.core.protocol.NoticeLevel.WARN, "Voice connection lost"))
            } else if (s.talking && now - s.lastVoiceAt > cfg.talkStopMs) {
                s.talking = false
                backend.onEvent(VoxEvent.TalkStopped(s.participant))
            }
        }
        // Fresh key + session before the outbound sequence (part of the GCM nonce) can wrap; the client
        // reconnects on any new ServerInfo.
        for (id in sessions.values.filter { it.codec.needsRekey }.map { it.participant }) sendControl(id, openSession(id))
        calls.tick()
        occlusion?.prune()
    }

    /** Pulls one 20 ms frame from every registered [AudioSource]. */
    fun tickSources() {
        for ((id, src) in sources) {
            val opus = src.source.nextFrame() ?: continue
            val pose = src.source.pose
            val state = participants[id] ?: continue
            if (state.virtualPose != pose) participants.update(id) { it.copy(virtualPose = pose) }
            route(id, VoicePacket.VoiceUp(src.sequence++, 0, opus))
        }
    }

    private companion object {
        const val TICK_MS = 250L
        const val CALL_TIMEOUT_S = 5L
    }
}
