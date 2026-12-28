package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose
import lol.simeon.vox.api.VoiceCategory
import lol.simeon.vox.core.protocol.VoicePacket

/**
 * Decides who hears a voice frame and how loud. Pure function over immutable inputs so it can be
 * unit-tested without any network or game: (speaker, frame, positions, states) -> deliveries.
 *
 * Precedence per listener: broadcast > channel > call > group > proximity. A listener receives a frame at most once,
 * except spectators who get their own SPECTATE copy.
 */
class Router(
    @Volatile var config: RoutingConfig,
    private val groups: GroupView,
    private val volumes: VolumeTable,
    @Volatile var occlusion: OcclusionProvider = OcclusionProvider.NONE,
) {
    private class Planned(val category: VoiceCategory, val gain: Float, val positional: Boolean)

    /** Everything [route] needs for one frame, so the planning steps do not pass six parameters around. */
    private inner class Frame(
        val speaker: ParticipantState,
        val packet: VoicePacket.VoiceUp,
        val snapshot: WorldSnapshot,
        val participants: Map<ParticipantId, ParticipantState>,
        val maxDistance: Double?,
    ) {
        // virtualPose first: for streams and web users it is set right before routing, the snapshot lags a tick.
        val speakerPose: Pose? = speaker.virtualPose ?: snapshot[speaker.id]
        val planned = LinkedHashMap<ParticipantId, Planned>()

        fun plan(listener: ParticipantId, category: VoiceCategory, gain: Float, positional: Boolean = false) {
            if (listener != speaker.id) planned[listener] = Planned(category, gain, positional)
        }
    }

    fun route(
        speakerId: ParticipantId,
        packet: VoicePacket.VoiceUp,
        snapshot: WorldSnapshot,
        participants: Map<ParticipantId, ParticipantState>,
        /** Proximity range for this frame only (addon override); wins over whisper and speaker ranges. */
        maxDistance: Double? = null,
    ): List<Delivery> {
        val speaker = participants[speakerId] ?: return emptyList()
        if (speaker.muted) return emptyList()
        val frame = Frame(speaker, packet, snapshot, participants, maxDistance)

        when {
            speaker.broadcast -> planBroadcast(frame)
            packet.channel && speaker.activeChannel != null && speaker.activeChannel in speaker.channels ->
                planChannel(frame)
            speaker.callPeer != null -> frame.plan(speaker.callPeer, VoiceCategory.GROUP, 1f)
            else -> {
                planGroup(frame)
                if (proximityApplies(frame)) planProximity(frame)
            }
        }

        val out = ArrayList<Delivery>(frame.planned.size)
        deliverPlanned(frame, out)
        deliverSpectators(frame, out)
        return out
    }

    private fun planBroadcast(f: Frame) {
        for (id in f.participants.keys) f.plan(id, VoiceCategory.GLOBAL, 1f)
    }

    private fun planChannel(f: Frame) {
        val channel = f.speaker.activeChannel ?: return
        for (id in groups.channelMembers(channel)) f.plan(id, VoiceCategory.CHANNEL, 1f)
    }

    private fun planGroup(f: Frame) {
        val group = f.speaker.group?.takeIf { config.groupsEnabled } ?: return
        for (id in groups.groupMembers(group)) f.plan(id, VoiceCategory.GROUP, 1f)
    }

    private fun proximityApplies(f: Frame): Boolean {
        if (f.packet.groupOnly || f.speakerPose == null) return false
        val group = f.speaker.group?.takeIf { config.groupsEnabled } ?: return true
        return !groups.isIsolated(group) && config.groupProximity
    }

    private fun planProximity(f: Frame) {
        val cfg = config
        val speakerPose = f.speakerPose ?: return
        val maxDistance = f.maxDistance
            ?: if (f.packet.whisper) cfg.whisperDistance else f.speaker.maxDistance ?: cfg.maxDistance
        val category = f.speaker.category ?: VoiceCategory.PROXIMITY
        for (id in f.snapshot.spatial.query(speakerPose, maxDistance)) {
            if (id == f.speaker.id || f.planned.containsKey(id) || !f.participants.containsKey(id)) continue
            val pose = f.snapshot[id] ?: continue
            val distance = speakerPose.distanceTo(pose)
            if (distance > maxDistance) continue
            val gain = proximityGain(f.speaker, speakerPose, id, pose, distance, maxDistance)
            if (gain >= cfg.minAudibleGain) f.plan(id, category, gain, positional = true)
        }
    }

    private fun proximityGain(
        speaker: ParticipantState,
        speakerPose: Pose,
        listener: ParticipantId,
        listenerPose: Pose,
        distance: Double,
        maxDistance: Double,
    ): Float {
        var gain = config.gainCurve.gain(distance, maxDistance)
        if (gain < config.minAudibleGain || speaker.occlusionScale <= 0f) return gain
        val occluded = occlusion.gain(speaker.id, speakerPose, listener, listenerPose)
        gain *= 1f - (1f - occluded) * speaker.occlusionScale
        return gain
    }

    private fun deliverPlanned(f: Frame, out: MutableList<Delivery>) {
        for ((listenerId, p) in f.planned) {
            val listener = f.participants[listenerId] ?: continue
            if (listener.deafened) continue
            val gain = p.gain * volumes[listenerId, f.speaker.id]
            if (gain < config.minAudibleGain) continue
            out += Delivery(listenerId, packet(f, p.category, p.positional, gain))
        }
    }

    /** Spectators hear what their target hears, plus the target's own voice. */
    private fun deliverSpectators(f: Frame, out: MutableList<Delivery>) {
        for (spectator in f.participants.values) {
            val target = spectator.spectating ?: continue
            if (spectator.id == f.speaker.id || spectator.deafened || f.planned.containsKey(spectator.id)) continue
            val base = if (target == f.speaker.id) 1f else f.planned[target]?.gain ?: continue
            val gain = base * volumes[spectator.id, f.speaker.id]
            if (gain < config.minAudibleGain) continue
            out += Delivery(spectator.id, packet(f, VoiceCategory.SPECTATE, positional = false, gain))
        }
    }

    private fun packet(f: Frame, category: VoiceCategory, positional: Boolean, gain: Float) = VoicePacket.VoiceDown(
        speaker = f.speaker.id,
        sequence = f.packet.sequence,
        category = category,
        positional = positional,
        gain = gain,
        x = f.speakerPose?.x?.toFloat() ?: 0f,
        y = f.speakerPose?.y?.toFloat() ?: 0f,
        z = f.speakerPose?.z?.toFloat() ?: 0f,
        opus = f.packet.opus,
    )
}
