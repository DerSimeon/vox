package lol.simeon.vox.client

/** Who a transmitted frame is aimed at; maps onto the [lol.simeon.vox.core.protocol.VoiceFlags]. */
enum class TalkTarget {
    PROXIMITY,
    GROUP_ONLY,
    CHANNEL,
}
