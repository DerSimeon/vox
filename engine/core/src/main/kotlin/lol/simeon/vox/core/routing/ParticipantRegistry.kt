package lol.simeon.vox.core.routing

import lol.simeon.vox.api.ParticipantId

/**
 * Registry of participants. Copy-on-write map: writes are synchronised (they come from both the game
 * thread and the voice thread), [snapshot] reads are lock-free and always see a consistent map.
 */
class ParticipantRegistry {
    @Volatile
    private var states: Map<ParticipantId, ParticipantState> = emptyMap()
    private var nextId = 1

    val snapshot: Map<ParticipantId, ParticipantState> get() = states

    operator fun get(id: ParticipantId): ParticipantState? = states[id]

    @Synchronized
    fun allocateId(): ParticipantId = ParticipantId(nextId++)

    @Synchronized
    fun add(state: ParticipantState) {
        states = states + (state.id to state)
    }

    @Synchronized
    fun remove(id: ParticipantId): ParticipantState? {
        val old = states[id] ?: return null
        states = states - id
        return old
    }

    /** Applies [update] to the state, returns the new state or null if unknown. */
    @Synchronized
    fun update(id: ParticipantId, update: (ParticipantState) -> ParticipantState): ParticipantState? {
        val old = states[id] ?: return null
        val new = update(old)
        if (new != old) states = states + (id to new)
        return new
    }

    fun find(predicate: (ParticipantState) -> Boolean): ParticipantState? = states.values.firstOrNull(predicate)
}
