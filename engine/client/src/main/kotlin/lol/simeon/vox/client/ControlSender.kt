package lol.simeon.vox.client

import lol.simeon.vox.core.protocol.ControlMessage

/** Reliable path to the server (custom payload on the game connection, WebSocket for web). */
fun interface ControlSender {
    fun send(message: ControlMessage)
}
