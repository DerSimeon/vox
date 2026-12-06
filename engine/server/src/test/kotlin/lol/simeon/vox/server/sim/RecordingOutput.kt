package lol.simeon.vox.server.sim

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.client.AudioOutput
import lol.simeon.vox.client.SpatialParams
import kotlin.math.sqrt

/** Collects everything played back, per speaker. Synchronised: the loopback test reads from another thread. */
class RecordingOutput : AudioOutput {
    class Played(val params: SpatialParams, val rms: Double)

    val played = HashMap<ParticipantId, MutableList<Played>>()
    val stopped = ArrayList<ParticipantId>()

    @Synchronized
    override fun play(speaker: ParticipantId, pcm: ShortArray, params: SpatialParams) {
        var s = 0.0
        for (v in pcm) s += v.toDouble() * v
        played.getOrPut(speaker) { ArrayList() } += Played(params, sqrt(s / pcm.size))
    }

    @Synchronized
    override fun stop(speaker: ParticipantId) { stopped += speaker }
    override fun close() = Unit

    @Synchronized
    fun frames(speaker: ParticipantId): List<Played> = played[speaker].orEmpty().toList()
    @Synchronized
    fun clear() { played.clear(); stopped.clear() }
}
