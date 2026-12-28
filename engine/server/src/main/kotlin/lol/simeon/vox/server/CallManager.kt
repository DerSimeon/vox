package lol.simeon.vox.server

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.VoxPermissions
import lol.simeon.vox.core.protocol.CallPhase
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.protocol.NoticeLevel

/**
 * 1:1 calls between players. Ringing calls live here; an active call is [callPeer][lol.simeon.vox.core.routing.ParticipantState.callPeer]
 * on both sides, which is all the router needs. Only the two people involved are ever told. Voice thread only.
 */
internal class CallManager(private val server: VoiceServer, private val now: () -> Long) {
    private class Ring(val callee: ParticipantId, val since: Long)

    /** Keyed by caller. */
    private val ringing = HashMap<ParticipantId, Ring>()

    fun start(caller: ParticipantId, callee: ParticipantId) {
        val target = server.participants[callee]
        when {
            server.participants[caller]?.isPlayer != true -> error(caller, "Only players can make calls")
            !server.hasPermission(caller, VoxPermissions.CALL) -> error(caller, "You may not make calls")
            caller == callee -> error(caller, "You cannot call yourself")
            target?.isPlayer != true || !server.isConnected(callee) -> error(caller, "That player cannot be reached")
            ringing[callee]?.callee == caller -> accept(caller) // both called each other
            busy(caller) -> error(caller, "You are already in a call")
            busy(callee) -> error(caller, "${name(callee)} is busy")
            else -> {
                ringing[caller] = Ring(callee, now())
                send(caller, CallPhase.OUTGOING, callee)
                send(callee, CallPhase.INCOMING, caller)
            }
        }
    }

    fun accept(callee: ParticipantId) {
        val caller = callerOf(callee) ?: return
        ringing.remove(caller)
        connect(caller, callee)
        connect(callee, caller)
    }

    /** Hangs up, cancels or declines, whichever applies to [id]. */
    fun end(id: ParticipantId) {
        val active = server.participants[id]?.callPeer
        val outgoing = ringing[id]?.callee
        val caller = callerOf(id)
        when {
            active != null -> close(id, active, "Call with ${name(id)} ended")
            outgoing != null -> close(id, outgoing, "Missed call from ${name(id)}")
            caller != null -> close(id, caller, "${name(id)} declined the call")
        }
    }

    fun relayAvatar(from: ParticipantId, avatar: ControlMessage.CallAvatar) {
        val peer = server.participants[from]?.callPeer ?: return
        server.sendControl(peer, avatar)
    }

    /** Gives up on calls nobody answered. */
    fun tick() {
        val expired = ringing.filterValues { now() - it.since >= RING_TIMEOUT_MS }.keys
        for (caller in expired) {
            notice(caller, "No answer")
            end(caller)
        }
    }

    private fun connect(id: ParticipantId, peer: ParticipantId) {
        server.participants.update(id) { it.copy(callPeer = peer) }
        send(id, CallPhase.ACTIVE, peer)
    }

    private fun close(id: ParticipantId, peer: ParticipantId, peerNotice: String) {
        ringing.remove(id)
        ringing.remove(peer)
        for (p in listOf(id, peer)) {
            server.participants.update(p) { it.copy(callPeer = null) }
            send(p, CallPhase.IDLE, null)
        }
        notice(peer, peerNotice)
    }

    private fun callerOf(callee: ParticipantId) = ringing.entries.firstOrNull { it.value.callee == callee }?.key
    private fun busy(id: ParticipantId) = server.participants[id]?.callPeer != null || id in ringing || callerOf(id) != null
    private fun name(id: ParticipantId) = server.participants[id]?.identity?.displayName ?: id.toString()

    private fun send(id: ParticipantId, phase: CallPhase, peer: ParticipantId?) =
        server.sendControl(id, ControlMessage.CallState(phase, peer))

    private fun notice(id: ParticipantId, text: String) = server.sendControl(id, ControlMessage.Notice(NoticeLevel.INFO, text))
    private fun error(id: ParticipantId, text: String) = server.sendControl(id, ControlMessage.Notice(NoticeLevel.ERROR, text))

    private companion object {
        const val RING_TIMEOUT_MS = 30_000L
    }
}
