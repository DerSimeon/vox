package lol.simeon.vox.api

@JvmInline
value class ChannelId(val value: String) {
    override fun toString(): String = value
}
