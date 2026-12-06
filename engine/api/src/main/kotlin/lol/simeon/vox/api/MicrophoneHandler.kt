package lol.simeon.vox.api

/** Runs on the voice thread for every microphone frame, highest priority first. Must not block. */
fun interface MicrophoneHandler {
    fun handle(frame: MicrophoneFrame)
}
