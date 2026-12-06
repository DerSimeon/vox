package lol.simeon.vox.api

@JvmInline
value class GroupId(val value: Int) {
    override fun toString(): String = "G$value"
}
