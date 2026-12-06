package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.core.protocol.VoicePacket

/** One routed frame: send [packet] to [listener]. */
class Delivery(val listener: ParticipantId, val packet: VoicePacket.VoiceDown)
