package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ParticipantId
import java.util.concurrent.ConcurrentHashMap

/** Per listener/speaker gain multipliers (server-side mutes = 0, boosts > 1). Default 1. */
class VolumeTable {
    private val gains = ConcurrentHashMap<Long, Float>()

    operator fun get(listener: ParticipantId, speaker: ParticipantId): Float = gains[key(listener, speaker)] ?: 1f

    operator fun set(listener: ParticipantId, speaker: ParticipantId, gain: Float) {
        if (gain == 1f) gains.remove(key(listener, speaker)) else gains[key(listener, speaker)] = gain.coerceIn(0f, 4f)
    }

    fun forget(participant: ParticipantId) {
        gains.keys.removeIf { (it ushr 32).toInt() == participant.value || it.toInt() == participant.value }
    }

    private fun key(listener: ParticipantId, speaker: ParticipantId): Long =
        (listener.value.toLong() shl 32) or (speaker.value.toLong() and 0xFFFF_FFFFL)
}
