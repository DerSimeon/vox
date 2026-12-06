package lol.simeon.vox.mod.net

import lol.simeon.vox.core.protocol.ControlCodec
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.mod.VoxMod
import io.netty.buffer.ByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier

/** The reliable control channel (`vox:ctrl`): one [ControlMessage] encoded with [ControlCodec] per payload. */
class ControlPayload(val data: ByteArray) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<ControlPayload> = TYPE

    fun decode(): ControlMessage = ControlCodec.decode(data)

    companion object {
        val ID: Identifier = Identifier.fromNamespaceAndPath(VoxMod.MOD_ID, "ctrl")
        val TYPE: CustomPacketPayload.Type<ControlPayload> = CustomPacketPayload.Type(ID)
        /**
         * Raw bytes, no length prefix: the Paper plugin talks plugin-messaging on the same channel and sees
         * exactly the payload body, so both sides must agree on "the whole body is one ControlCodec message".
         */
        val CODEC: StreamCodec<ByteBuf, ControlPayload> = StreamCodec.of(
            { buf, payload -> buf.writeBytes(payload.data) },
            { buf ->
                val n = buf.readableBytes()
                require(n <= ControlCodec.MAX_SIZE) { "control payload too large: $n" }
                ControlPayload(ByteArray(n).also { buf.readBytes(it) })
            },
        )

        fun of(message: ControlMessage) = ControlPayload(ControlCodec.encode(message))
    }
}
