package lol.simeon.vox.core.protocol

/** A volume category the client should offer a slider for; [name] is the stable key for saved volumes. */
data class CategoryInfo(val id: Int, val name: String, val displayName: String)
