package lol.simeon.vox.core.protocol

enum class NoticeLevel(val id: Int) {
    INFO(0),
    WARN(1),
    ERROR(2);

    companion object {
        fun fromId(id: Int) = entries.firstOrNull { it.id == id } ?: INFO
    }
}
