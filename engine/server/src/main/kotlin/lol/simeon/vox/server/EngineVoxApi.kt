package lol.simeon.vox.server

import lol.simeon.vox.api.AudioDecoder
import lol.simeon.vox.api.AudioEncoder
import lol.simeon.vox.api.AudioSource
import lol.simeon.vox.api.FRAME_SAMPLES
import lol.simeon.vox.api.MicrophoneFrame
import lol.simeon.vox.api.MicrophoneHandler
import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoiceCategory
import lol.simeon.vox.api.ChannelId
import lol.simeon.vox.api.GroupId
import lol.simeon.vox.api.Identity
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.VoxApi
import lol.simeon.vox.api.VoxEvent
import lol.simeon.vox.api.VoxEventListener
import lol.simeon.vox.core.audio.OpusCodecs
import lol.simeon.vox.core.protocol.ControlMessage
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * [VoxApi] implementation shared by every host. Hosts expose it (Fabric/NeoForge: `VoxApi` holder,
 * Paper: services manager) and forward engine events to [dispatch].
 */
class EngineVoxApi(private val server: VoiceServer, override val version: String) : VoxApi {
    private val listeners = CopyOnWriteArrayList<VoxEventListener>()

    fun dispatch(event: VoxEvent) {
        for (l in listeners) {
            try {
                l.onEvent(event)
            } catch (e: RuntimeException) {
                // one misbehaving addon must not break the others
            }
        }
    }

    override fun participant(player: UUID): ParticipantId? = server.participant(player)
    override fun identity(id: ParticipantId): Identity? = server.participants[id]?.identity
    override fun participants(): Collection<ParticipantId> = server.participants.snapshot.keys

    override fun isTalking(id: ParticipantId): Boolean = server.isTalking(id)
    override fun isMuted(id: ParticipantId): Boolean = server.participants[id]?.muted ?: false
    override fun setMuted(id: ParticipantId, muted: Boolean, by: ParticipantId?) = server.setMuted(id, muted, by)

    override fun setDeafened(id: ParticipantId, deafened: Boolean) = server.updateState(id) { it.copy(deafened = deafened) }

    override fun setVolume(listener: ParticipantId, speaker: ParticipantId, gain: Float) {
        server.volumes[listener, speaker] = gain
    }

    override fun groupOf(id: ParticipantId): GroupId? = server.participants[id]?.group

    // Groups go through the same code path clients use, synchronously on the voice thread.
    override fun createGroup(owner: ParticipantId, name: String, password: String?, isolated: Boolean): GroupId =
        server.call {
            server.handleControlNow(owner, ControlMessage.GroupCreate(name, password, isolated))
            server.participants[owner]?.group ?: GroupId(-1)
        }

    override fun joinGroup(id: ParticipantId, group: GroupId, password: String?): Boolean = server.call {
        server.handleControlNow(id, ControlMessage.GroupJoin(group, password))
        server.participants[id]?.group == group
    }

    override fun leaveGroup(id: ParticipantId) = server.handleControl(id, ControlMessage.GroupLeave)

    override fun channels(): Collection<ChannelId> = server.groups.channels.map { it.id }

    override fun joinChannel(id: ParticipantId, channel: ChannelId): Boolean {
        if (server.groups.channel(channel) == null) return false
        server.handleControl(id, ControlMessage.ChannelJoin(channel))
        return true
    }

    override fun leaveChannel(id: ParticipantId, channel: ChannelId) = server.handleControl(id, ControlMessage.ChannelLeave(channel))

    override fun setOcclusionScale(id: ParticipantId, scale: Float?) {
        server.updateState(id) { it.copy(occlusionScale = scale ?: 1f) }
    }

    override fun registerAudioSource(source: AudioSource): ParticipantId = server.registerAudioSource(source)
    override fun unregisterAudioSource(id: ParticipantId) = server.removeParticipant(id)

    override fun addMicrophoneHandler(handler: MicrophoneHandler, priority: Int) = server.addMicrophoneHandler(handler, priority)
    override fun removeMicrophoneHandler(handler: MicrophoneHandler) = server.removeMicrophoneHandler(handler)

    override fun registerCategory(name: String, displayName: String): VoiceCategory = server.registerCategory(name, displayName)
    override fun createStream(name: String, category: VoiceCategory): ParticipantId = server.createStream(name, category)
    override fun closeStream(stream: ParticipantId) = server.removeParticipant(stream)

    override fun sendFrame(stream: ParticipantId, opus: ByteArray, listeners: Collection<ParticipantId>) {
        checkFrame(opus)
        server.sendFrame(stream, opus, listeners)
    }

    override fun sendFrame(stream: ParticipantId, opus: ByteArray, pose: Pose, maxDistance: Double?) {
        checkFrame(opus)
        server.sendFrame(stream, opus, pose, maxDistance)
    }

    private fun checkFrame(opus: ByteArray) =
        require(opus.size <= MicrophoneFrame.MAX_OPUS_BYTES) { "Opus frame too large: ${opus.size} bytes" }

    private val codecs by lazy { OpusCodecs.best() }

    override fun createEncoder(): AudioEncoder {
        val encoder = codecs.createEncoder()
        return object : AudioEncoder {
            override fun encode(pcm: ShortArray): ByteArray = encoder.encode(pcm)
            override fun close() = encoder.close()
        }
    }

    override fun createDecoder(): AudioDecoder {
        val decoder = codecs.createDecoder()
        return object : AudioDecoder {
            override fun decode(opus: ByteArray?): ShortArray = ShortArray(FRAME_SAMPLES).also { decoder.decode(opus, it) }
            override fun close() = decoder.close()
        }
    }

    override fun addListener(listener: VoxEventListener) { listeners += listener }
    override fun removeListener(listener: VoxEventListener) { listeners -= listener }
}
