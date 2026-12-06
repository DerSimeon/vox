package lol.simeon.vox.api

/**
 * Volume bucket a listener hears a frame in; every category gets its own volume slider on the client.
 * Built-ins use ids below [FIRST_CUSTOM]; addons get more from [VoxApi.registerCategory].
 * Whether a frame is positional is decided per frame, not by its category.
 */
class VoiceCategory(val id: Int, val name: String) {
    init {
        require(id in 0..MAX_ID) { "Category id $id out of range 0..$MAX_ID" }
    }

    override fun equals(other: Any?) = other is VoiceCategory && other.id == id
    override fun hashCode() = id
    override fun toString() = name

    companion object {
        val PROXIMITY = VoiceCategory(0, "proximity")
        val GROUP = VoiceCategory(1, "group")
        val CHANNEL = VoiceCategory(2, "channel")
        val GLOBAL = VoiceCategory(3, "global")
        val SPECTATE = VoiceCategory(4, "spectate")
        val BUILT_IN = listOf(PROXIMITY, GROUP, CHANNEL, GLOBAL, SPECTATE)

        const val FIRST_CUSTOM = 16
        /** The wire format keeps the top bit of the category byte for the positional flag. */
        const val MAX_ID = 127

        /** Built-in category for [id], or a placeholder named `custom-<id>` (clients learn names from the server). */
        fun fromId(id: Int): VoiceCategory = BUILT_IN.firstOrNull { it.id == id } ?: VoiceCategory(id, "custom-$id")
    }
}
