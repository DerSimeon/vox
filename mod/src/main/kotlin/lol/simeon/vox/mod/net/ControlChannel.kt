package lol.simeon.vox.mod.net

import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.core.protocol.ProtocolException
import lol.simeon.vox.mod.VoxMod
import net.minecraft.server.level.ServerPlayer

//? if fabric {
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
//?} else {
/*import net.neoforged.neoforge.network.PacketDistributor
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent
import net.neoforged.neoforge.network.handling.IPayloadHandler
*///?}

/**
 * Server side of the reliable control channel, on the loader's own networking API (not Architectury's, whose
 * wrapper adds framing the Paper plugin would not understand). The payload body is exactly one
 * ControlCodec message, so mod clients and the Paper plugin interoperate.
 */
object ControlChannel {
    @Volatile
    var serverReceiver: ((ServerPlayer, ControlMessage) -> Unit)? = null

    @Volatile
    internal var clientReceiver: ((ControlMessage) -> Unit)? = null

    fun sendToPlayer(player: ServerPlayer, message: ControlMessage) {
        //? if fabric {
        if (ServerPlayNetworking.canSend(player, ControlPayload.TYPE)) ServerPlayNetworking.send(player, ControlPayload.of(message))
        //?} else {
        /*if (player.connection.hasChannel(ControlPayload.TYPE)) PacketDistributor.sendToPlayer(player, ControlPayload.of(message))
        *///?}
    }

    internal fun decode(payload: ControlPayload, from: String): ControlMessage? = try {
        payload.decode()
    } catch (e: ProtocolException) {
        VoxMod.logger.warn("Bad control message from $from: ${e.message}")
        null
    }

    //? if fabric {
    fun registerFabric() {
        //? if >=26.1 {
        PayloadTypeRegistry.serverboundPlay().register(ControlPayload.TYPE, ControlPayload.CODEC)
        PayloadTypeRegistry.clientboundPlay().register(ControlPayload.TYPE, ControlPayload.CODEC)
        //?} else {
        /*PayloadTypeRegistry.playC2S().register(ControlPayload.TYPE, ControlPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(ControlPayload.TYPE, ControlPayload.CODEC)
        *///?}
        ServerPlayNetworking.registerGlobalReceiver(ControlPayload.TYPE) { payload, context ->
            val message = decode(payload, context.player().scoreboardName) ?: return@registerGlobalReceiver
            serverReceiver?.invoke(context.player(), message)
        }
    }
    //?} else {
    /*fun registerNeoForge(event: RegisterPayloadHandlersEvent) {
        // optional: NeoForge clients may join servers without the mod (vanilla, Paper plugin, ...)
        val handler = IPayloadHandler<ControlPayload> { payload, context ->
            val player = context.player()
            if (context.flow().isServerbound) {
                val server = player as? ServerPlayer ?: return@IPayloadHandler
                val message = decode(payload, server.scoreboardName) ?: return@IPayloadHandler
                serverReceiver?.invoke(server, message)
            } else {
                val message = decode(payload, "server") ?: return@IPayloadHandler
                clientReceiver?.invoke(message)
            }
        }
        // both handlers given explicitly: since 26.x a missing client handler must come from a separate client event
        event.registrar("1").optional().playBidirectional(ControlPayload.TYPE, ControlPayload.CODEC, handler, handler)
    }
    *///?}
}
