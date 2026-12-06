package lol.simeon.vox.core.protocol

import lol.simeon.vox.api.ChannelId

data class ChannelInfo(val channel: ChannelId, val displayName: String, val positional: Boolean, val joinable: Boolean)
