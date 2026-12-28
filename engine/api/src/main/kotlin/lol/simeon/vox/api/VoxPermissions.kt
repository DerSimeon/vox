package lol.simeon.vox.api

/** Permission keys understood by the engine. Platforms map these to their permission system. */
object VoxPermissions {
    const val TALK = "vox.talk"
    const val LISTEN = "vox.listen"
    const val WHISPER = "vox.whisper"
    const val GROUP_CREATE = "vox.group.create"
    const val GROUP_JOIN = "vox.group.join"
    const val CALL = "vox.call"
    const val CHANNEL_PREFIX = "vox.channel."
    const val GLOBAL_TALK = "vox.global"
    const val ADMIN = "vox.admin"
    const val ADMIN_SPECTATE = "vox.admin.spectate"
    const val ADMIN_MUTE = "vox.admin.mute"
    const val ADMIN_OCCLUSION = "vox.admin.occlusion"
    const val WEB = "vox.web"
    const val BYPASS_MUTE = "vox.bypass.mute"

    fun channel(id: ChannelId): String = CHANNEL_PREFIX + id.value
}
