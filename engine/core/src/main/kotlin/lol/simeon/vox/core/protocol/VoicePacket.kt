package lol.simeon.vox.core.protocol

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.VoiceCategory

/** Unreliable datagram payloads. Every one of these is sealed with the session key on the wire. */
sealed interface VoicePacket {
    val type: PacketType

    /** First packet from a client. Successful decryption proves the client holds the session secret. */
    data class Hello(val protocolVersion: Int, val clientTime: Long) : VoicePacket {
        override val type get() = PacketType.HELLO
    }

    data class HelloAck(val serverTime: Long) : VoicePacket {
        override val type get() = PacketType.HELLO_ACK
    }

    data class Ping(val clientTime: Long) : VoicePacket {
        override val type get() = PacketType.PING
    }

    data class Pong(val clientTime: Long, val serverTime: Long) : VoicePacket {
        override val type get() = PacketType.PONG
    }

    data object Keepalive : VoicePacket {
        override val type get() = PacketType.KEEPALIVE
    }

    /** Client to server. [sequence] is the speaker's own frame counter (independent of the packet seq). */
    class VoiceUp(
        val sequence: Int,
        val flags: Int,
        val opus: ByteArray,
    ) : VoicePacket {
        override val type get() = PacketType.VOICE_UP

        val whisper: Boolean get() = flags and VoiceFlags.WHISPER != 0
        val groupOnly: Boolean get() = flags and VoiceFlags.GROUP_ONLY != 0
        val channel: Boolean get() = flags and VoiceFlags.CHANNEL != 0

        override fun toString() = "VoiceUp(seq=$sequence, flags=$flags, ${opus.size}B)"
    }

    /** Server to listener. Carries who is speaking, how loud, and (for positional audio) where. */
    class VoiceDown(
        val speaker: ParticipantId,
        val sequence: Int,
        val category: VoiceCategory,
        /** True = play at (x, y, z); false = play centred ("in the ear"). */
        val positional: Boolean,
        val gain: Float,
        val x: Float,
        val y: Float,
        val z: Float,
        val opus: ByteArray,
    ) : VoicePacket {
        override val type get() = PacketType.VOICE_DOWN

        override fun toString() =
            "VoiceDown(speaker=$speaker, seq=$sequence, cat=$category, gain=$gain, pos=($x,$y,$z), ${opus.size}B)"
    }

    data class Bye(val reason: ByeReason) : VoicePacket {
        override val type get() = PacketType.BYE
    }
}
