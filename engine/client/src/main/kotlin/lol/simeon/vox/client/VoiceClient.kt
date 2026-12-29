package lol.simeon.vox.client

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.core.audio.JitterBuffer
import lol.simeon.vox.core.audio.OpusCodecFactory
import lol.simeon.vox.core.audio.OpusEncoder
import lol.simeon.vox.core.audio.Resampler
import lol.simeon.vox.core.audio.VoiceActivityDetector
import lol.simeon.vox.core.protocol.ByeReason
import lol.simeon.vox.core.protocol.CallPhase
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.protocol.Direction
import lol.simeon.vox.core.protocol.PacketCodec
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.core.protocol.ProtocolException
import lol.simeon.vox.core.protocol.VoiceFlags
import lol.simeon.vox.core.protocol.VoicePacket
import lol.simeon.vox.core.session.SessionCodec
import lol.simeon.vox.core.transport.Clock
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Loader-agnostic client engine. The platform supplies audio devices, the control channel and a datagram
 * transport; this class does handshake, capture -> VAD/PTT -> encode -> send, and receive -> jitter ->
 * decode -> spatialised playback. Everything runs on one audio thread driven by [tick] every 20 ms.
 */
class VoiceClient(
    @Volatile var config: VoiceClientConfig,
    private val codec: OpusCodecFactory,
    output: AudioOutput,
    private val control: ControlSender,
    private val transportFactory: ClientTransport.Factory,
    private val clock: Clock = Clock.SYSTEM,
    /** Null = platform calls [tick] itself (tests). */
    private val scheduler: ScheduledExecutorService? = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "vox-client-audio").apply { isDaemon = true }
    },
) : AutoCloseable {
    val roster = ClientRoster()

    @Volatile
    private var output: AudioOutput = output

    @Volatile
    var state: ConnectionState = ConnectionState.DISCONNECTED
        private set

    @Volatile
    var participantId: ParticipantId? = null
        private set

    @Volatile
    var settings: lol.simeon.vox.core.protocol.VoiceSettings? = null
        private set

    @Volatile
    var rttMs: Int = -1
        private set

    /** This client's 1:1 call. */
    @Volatile
    var call: ControlMessage.CallState = NO_CALL
        private set

    /** Latest look of the call peer; null until the first update of an active call. */
    @Volatile
    var callAvatar: ControlMessage.CallAvatar? = null
        private set

    // ---- user controls (any thread) ----
    @Volatile var pushToTalkPressed: Boolean = false
    /** Opens the microphone regardless of talk mode (addon keys such as a radio). */
    @Volatile var forceTransmit: Boolean = false
    @Volatile var whisperPressed: Boolean = false
    @Volatile var talkTarget: TalkTarget = TalkTarget.PROXIMITY
    @Volatile var microphoneMuted: Boolean = false
    @Volatile var deafened: Boolean = false

    @Volatile
    var capture: AudioCapture? = null
        private set

    val speakers: Map<ParticipantId, SpeakerStream> get() = streams

    private val listeners = CopyOnWriteArrayList<(ClientEvent) -> Unit>()
    private val inbound = ConcurrentLinkedQueue<ByteBuffer>()
    private val controlInbound = ConcurrentLinkedQueue<ControlMessage>()
    private val streams = HashMap<ParticipantId, SpeakerStream>()
    private val activeSpeakers = HashSet<ParticipantId>()

    private var transport: ClientTransport? = null
    private var session: SessionCodec? = null
    private var serverInfo: ControlMessage.ServerInfo? = null
    private var fallbackHost: String = ""
    private var encoder: OpusEncoder? = null
    private var resampler: Resampler? = null
    private val vad = VoiceActivityDetector()
    private val captureBuffer = ShortArray(Protocol.FRAME_SAMPLES * 4)
    private val pending = ShortArray(Protocol.FRAME_SAMPLES * 8)
    private var pendingCount = 0
    private var frameSequence = 0

    @Volatile
    private var transmitting = false

    /** True while the microphone gate is open and frames are being sent. */
    val isTransmitting: Boolean get() = transmitting

    /** Level of the last captured frame in dBFS (-100 = silence); for input meters. */
    @Volatile
    var microphoneLevelDb: Float = -100f
        private set

    /** Whether the voice-activity detector considers the microphone active right now. */
    val voiceDetected: Boolean get() = vad.isOpen

    private var lastHelloAt = 0L
    private var helloAttempts = 0
    private var lastSentAt = 0L
    private var lastReceivedAt = 0L
    private var lastPingAt = 0L
    private var tickHandle: ScheduledFuture<*>? = null

    fun addListener(listener: (ClientEvent) -> Unit) { listeners += listener }
    fun removeListener(listener: (ClientEvent) -> Unit) { listeners -= listener }

    // ---- lifecycle ----------------------------------------------------------------------------------------------

    fun start() {
        tickHandle = scheduler?.scheduleAtFixedRate({ runCatching { tick() } }, 0, Protocol.FRAME_MS.toLong(), TimeUnit.MILLISECONDS)
    }

    /** Swap the playback device; the old output is closed on the audio thread once speakers are stopped. */
    fun replaceOutput(next: AudioOutput) {
        onAudioThread {
            val old = output
            activeSpeakers.forEach { old.stop(it) }
            activeSpeakers.clear()
            output = next
            runCatching { old.close() }
        }
    }

    /** Attach a microphone (may be swapped at runtime when the user changes devices). */
    fun setCapture(capture: AudioCapture?) {
        val old = this.capture
        old?.stop()
        this.capture = capture
        if (old != null && old !== capture) onAudioThread { runCatching { old.close() } }
        resampler = capture?.let { if (it.sampleRate == Protocol.SAMPLE_RATE) null else Resampler(it.sampleRate, Protocol.SAMPLE_RATE) }
        pendingCount = 0
        capture?.start()
    }

    /** Called when the player has joined a server whose Vox support we want to use. */
    fun announce(fallbackHost: String) {
        this.fallbackHost = fallbackHost
        control.send(ControlMessage.ClientHello(Protocol.VERSION.toInt(), config.clientVersion))
    }

    /** Reliable message from the server; safe from any thread. */
    fun handleControl(message: ControlMessage) {
        controlInbound += message
    }

    fun disconnect(reason: String = "disconnected") {
        onAudioThread { doDisconnect(reason) }
    }

    /** Leaves the session and releases the audio devices; waits for it, as the process may exit right after. */
    override fun close() {
        tickHandle?.cancel(false)
        onAudioThread {
            doDisconnect("closed")
            runCatching { capture?.close() }
            capture = null
            runCatching { output.close() }
        }
        scheduler?.shutdown()
        scheduler?.awaitTermination(CLOSE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    }

    /** Audio devices belong to the audio thread (OpenAL contexts are thread local). Ignored after [close]. */
    private fun onAudioThread(task: () -> Unit) {
        if (scheduler == null) task() else if (!scheduler.isShutdown) scheduler.execute(task)
    }

    // ---- tick ---------------------------------------------------------------------------------------------------

    /** One 20 ms step. Public so tests and platforms without a scheduler can drive it. */
    fun tick() {
        val now = clock.millis()
        drainControl()
        drainInbound(now)
        maintainConnection(now)
        transmit()
        playback()
    }

    private fun drainControl() {
        while (true) {
            val m = controlInbound.poll() ?: break
            when (m) {
                is ControlMessage.ServerInfo -> connect(m)
                is ControlMessage.Notice -> emit(ClientEvent.Notice(m.level, m.text))
                is ControlMessage.Disconnect -> doDisconnect(m.reason)
                is ControlMessage.CallState -> { call = m; callAvatar = null }
                is ControlMessage.CallAvatar -> if (call.phase == CallPhase.ACTIVE) callAvatar = m
                else -> if (roster.apply(m)) emit(ClientEvent.RosterChanged)
            }
        }
    }

    private fun connect(info: ControlMessage.ServerInfo) {
        doDisconnect("reconnect", notify = false)
        serverInfo = info
        participantId = info.participantId
        settings = info.settings
        session = SessionCodec(info.sessionId, info.secret, Direction.CLIENT_TO_SERVER)
        val host = info.voiceHost.ifEmpty { fallbackHost }
        transport = try {
            transportFactory.open(host, info.voicePort, ::onDatagram)
        } catch (e: java.io.IOException) {
            setState(ConnectionState.FAILED)
            emit(ClientEvent.Notice(lol.simeon.vox.core.protocol.NoticeLevel.ERROR, "Cannot open voice socket: ${e.message}"))
            return
        }
        encoder = codec.createEncoder(config.encoder)
        helloAttempts = 0
        lastHelloAt = 0
        lastReceivedAt = clock.millis()
        setState(ConnectionState.CONNECTING)
    }

    private fun doDisconnect(reason: String, notify: Boolean = true) {
        session?.let { s -> transport?.let { t -> runCatching { t.send(s.encode(VoicePacket.Bye(ByeReason.NORMAL))) } } }
        transport?.close()
        transport = null
        session = null
        encoder?.close()
        encoder = null
        streams.values.forEach { it.close() }
        streams.clear()
        activeSpeakers.forEach { output.stop(it) }
        activeSpeakers.clear()
        roster.clear()
        call = NO_CALL
        callAvatar = null
        if (transmitting) { transmitting = false; emit(ClientEvent.Transmitting(false)) }
        if (state != ConnectionState.DISCONNECTED) {
            setState(ConnectionState.DISCONNECTED)
            if (notify) emit(ClientEvent.Disconnected(reason))
        }
    }

    private fun onDatagram(data: ByteBuffer) {
        inbound += ByteBuffer.wrap(ByteArray(data.remaining()).also { data.get(it) })
    }

    private fun drainInbound(now: Long) {
        val s = session ?: run { inbound.clear(); return }
        while (true) {
            val buf = inbound.poll() ?: break
            val header = PacketCodec.peekHeader(buf) ?: continue
            if (header.sessionId != s.sessionId) continue
            val decoded = try { s.decode(buf, header) } catch (e: ProtocolException) { continue }
            lastReceivedAt = now
            when (val p = decoded.packet) {
                is VoicePacket.HelloAck -> if (state != ConnectionState.CONNECTED) setState(ConnectionState.CONNECTED)
                is VoicePacket.Pong -> rttMs = (now - p.clientTime).toInt()
                is VoicePacket.VoiceDown -> if (!deafened) stream(p.speaker).push(p, now)
                is VoicePacket.Bye -> doDisconnect("server closed the session (${p.reason})")
                is VoicePacket.Ping -> send(VoicePacket.Pong(p.clientTime, now))
                VoicePacket.Keepalive, is VoicePacket.Hello, is VoicePacket.VoiceUp -> Unit
            }
        }
    }

    private fun maintainConnection(now: Long) {
        val info = serverInfo ?: return
        when (state) {
            ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> {
                if (now - lastHelloAt >= config.helloIntervalMs) {
                    if (helloAttempts++ >= config.helloAttempts) {
                        setState(ConnectionState.FAILED)
                        val text = "Voice server not reachable on UDP port ${info.voicePort}"
                        emit(ClientEvent.Notice(lol.simeon.vox.core.protocol.NoticeLevel.ERROR, text))
                        return
                    }
                    lastHelloAt = now
                    send(VoicePacket.Hello(Protocol.VERSION.toInt(), now))
                }
            }
            ConnectionState.CONNECTED -> {
                if (now - lastReceivedAt > info.settings.timeoutMs) {
                    setState(ConnectionState.RECONNECTING)
                    helloAttempts = 0
                    lastHelloAt = 0
                    return
                }
                if (now - lastSentAt >= info.settings.keepaliveMs) send(VoicePacket.Keepalive)
                if (now - lastPingAt >= config.pingIntervalMs) { lastPingAt = now; send(VoicePacket.Ping(now)) }
            }
            ConnectionState.DISCONNECTED, ConnectionState.FAILED -> Unit
        }
    }

    // ---- transmit -------------------------------------------------------------------------------------------------

    /** Captured audio is always analysed (level meter, VAD); it is only encoded and sent while connected. */
    private fun transmit() {
        val cap = capture ?: return
        val n = cap.read(captureBuffer)
        if (n > 0) {
            val samples = resampler?.process(captureBuffer, n) ?: captureBuffer.copyOf(n)
            appendPending(samples)
        }
        val frame = ShortArray(Protocol.FRAME_SAMPLES)
        while (pendingCount >= Protocol.FRAME_SAMPLES) {
            System.arraycopy(pending, 0, frame, 0, Protocol.FRAME_SAMPLES)
            pendingCount -= Protocol.FRAME_SAMPLES
            System.arraycopy(pending, Protocol.FRAME_SAMPLES, pending, 0, pendingCount)
            processCapturedFrame(frame, if (state == ConnectionState.CONNECTED) encoder else null)
        }
    }

    private fun appendPending(samples: ShortArray) {
        if (pendingCount + samples.size > pending.size) {
            // capture ran ahead of us (GC pause, hung tick); keep the newest samples
            val keep = pending.size - samples.size
            System.arraycopy(pending, pendingCount - keep, pending, 0, keep)
            pendingCount = keep
        }
        System.arraycopy(samples, 0, pending, pendingCount, samples.size)
        pendingCount += samples.size
    }

    private fun processCapturedFrame(frame: ShortArray, enc: OpusEncoder?) {
        val cfg = config
        if (cfg.microphoneGain != 1f) {
            for (i in frame.indices) frame[i] = (frame[i] * cfg.microphoneGain).toInt().coerceIn(-32768, 32767).toShort()
        }
        vad.openThresholdDb = cfg.vadOpenDb
        vad.closeThresholdDb = cfg.vadCloseDb
        vad.hangoverFrames = cfg.vadHangoverFrames
        val voice = vad.process(frame)
        microphoneLevelDb = vad.lastLevelDb
        val gateOpen = enc != null && !microphoneMuted && roster.self.canTalk && (forceTransmit || when (cfg.talkMode) {
            TalkMode.PUSH_TO_TALK -> pushToTalkPressed
            TalkMode.VOICE_ACTIVATION -> voice
        })
        if (gateOpen != transmitting) {
            transmitting = gateOpen
            emit(ClientEvent.Transmitting(gateOpen))
        }
        if (!gateOpen) return
        var flags = 0
        if (whisperPressed && roster.self.canWhisper) flags = flags or VoiceFlags.WHISPER
        when (talkTarget) {
            TalkTarget.GROUP_ONLY -> if (roster.self.group != null) flags = flags or VoiceFlags.GROUP_ONLY
            TalkTarget.CHANNEL -> flags = flags or VoiceFlags.CHANNEL
            TalkTarget.PROXIMITY -> Unit
        }
        send(VoicePacket.VoiceUp(frameSequence++, flags, enc!!.encode(frame)))
    }

    // ---- playback -------------------------------------------------------------------------------------------------

    private fun playback() {
        output.tick()
        val cfg = config
        val it = streams.entries.iterator()
        while (it.hasNext()) {
            val (id, stream) = it.next()
            val pcm = stream.pull()
            if (pcm == null) {
                if (activeSpeakers.remove(id)) {
                    output.stop(id)
                    emit(ClientEvent.SpeakerStopped(id))
                }
                if (clock.millis() - stream.lastPacketAt > STREAM_EVICT_MS) { stream.close(); it.remove() }
                continue
            }
            if (activeSpeakers.add(id)) emit(ClientEvent.SpeakerStarted(id))
            val base = stream.params ?: continue
            val categoryName = roster.categories[base.category.id]?.name ?: base.category.name
            val gain = cfg.outputGain * (roster.localVolumes[id] ?: 1f) * (cfg.categoryVolumes[categoryName] ?: 1f)
            output.play(id, pcm, if (gain == 1f) base else base.copy(gain = base.gain * gain))
        }
    }

    private fun stream(id: ParticipantId): SpeakerStream = streams.getOrPut(id) {
        val cfg = config
        SpeakerStream(id, codec.createDecoder(), JitterBuffer(cfg.jitterMinDepth, cfg.jitterMaxDepth, cfg.jitterInitialDepth))
    }

    // ---- helpers --------------------------------------------------------------------------------------------------

    private fun send(packet: VoicePacket) {
        val s = session ?: return
        val t = transport ?: return
        lastSentAt = clock.millis()
        t.send(s.encode(packet))
    }

    private fun setState(new: ConnectionState) {
        if (state == new) return
        state = new
        emit(ClientEvent.StateChanged(new))
    }

    private fun emit(event: ClientEvent) {
        for (l in listeners) runCatching { l(event) }
    }

    private companion object {
        val NO_CALL = ControlMessage.CallState(CallPhase.IDLE, null)
        const val STREAM_EVICT_MS = 30_000L
        const val CLOSE_TIMEOUT_MS = 2_000L
    }
}
