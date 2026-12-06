package lol.simeon.vox.api

/** Server-local numeric id of a voice participant. Cheap to put in every packet. */
@JvmInline
value class ParticipantId(val value: Int) {
    override fun toString(): String = "P$value"
}
