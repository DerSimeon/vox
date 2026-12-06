package lol.simeon.vox.server

import lol.simeon.vox.core.protocol.ControlMessage

/** Reliable control-message path to one participant (overrides [Backend.sendControl], e.g. for web sessions). */
fun interface ControlSink {
    fun send(message: ControlMessage)
}
