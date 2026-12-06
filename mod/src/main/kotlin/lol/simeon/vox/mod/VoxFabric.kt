package lol.simeon.vox.mod

//? if fabric {
import net.fabricmc.api.ModInitializer

class VoxFabric : ModInitializer {
    override fun onInitialize() {
        lol.simeon.vox.mod.net.ControlChannel.registerFabric()
        VoxMod.init()
    }
}
//?}
