package lol.simeon.vox.mod

//? if fabric {
import lol.simeon.vox.mod.client.VoxClientHost
import net.fabricmc.api.ClientModInitializer

class VoxFabricClient : ClientModInitializer {
    override fun onInitializeClient() {
        VoxClientHost.register()
    }
}
//?}
