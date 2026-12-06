package lol.simeon.vox.core.audio

import lol.simeon.vox.core.protocol.Protocol

interface OpusDecoder : AutoCloseable {
    /**
     * Decodes one frame into [pcm] (must hold at least [Protocol.FRAME_SAMPLES]).
     * Pass `null` for [packet] to run packet-loss concealment for a missing frame.
     * With [fec] = true and the *following* packet in [packet], the decoder reconstructs the lost frame from
     * that packet's in-band FEC data.
     * @return samples written (always [Protocol.FRAME_SAMPLES] for valid input).
     */
    fun decode(packet: ByteArray?, pcm: ShortArray, fec: Boolean = false): Int
}
