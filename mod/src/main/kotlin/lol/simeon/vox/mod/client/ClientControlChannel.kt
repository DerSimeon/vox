package lol.simeon.vox.mod.client

import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.mod.net.ControlChannel
import lol.simeon.vox.mod.net.ControlPayload
import net.minecraft.client.Minecraft

//? if fabric {
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
//?}

/** Client side of the control channel; see [ControlChannel]. */
object ClientControlChannel {
    fun register(receiver: (ControlMessage) -> Unit) {
        ControlChannel.clientReceiver = receiver
        //? if fabric {
        ClientPlayNetworking.registerGlobalReceiver(ControlPayload.TYPE) { payload, _ ->
            val message = ControlChannel.decode(payload, "server") ?: return@registerGlobalReceiver
            receiver(message)
        }
        //?}
    }

    /** @return false when the server has not registered the channel (no Vox on that server). */
    fun sendToServer(message: ControlMessage): Boolean {
        val connection = Minecraft.getInstance().connection ?: return false
        //? if fabric {
        if (!ClientPlayNetworking.canSend(ControlPayload.TYPE)) return false
        ClientPlayNetworking.send(ControlPayload.of(message))
        //?} else {
        /*if (!connection.hasChannel(ControlPayload.TYPE)) return false
        connection.send(ControlPayload.of(message))
        *///?}
        return true
    }
}
