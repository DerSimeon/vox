package lol.simeon.vox.mod

//? if neoforge {
/*import dev.architectury.utils.Env
import dev.architectury.utils.EnvExecutor
import lol.simeon.vox.mod.client.VoxClientHost
import lol.simeon.vox.mod.net.ControlChannel
import net.neoforged.bus.api.IEventBus
import net.neoforged.fml.common.Mod
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent

@Mod(VoxMod.MOD_ID)
class VoxNeoForge(modBus: IEventBus) {
    init {
        modBus.addListener<RegisterPayloadHandlersEvent> { ControlChannel.registerNeoForge(it) }
        VoxMod.init()
        EnvExecutor.runInEnv(Env.CLIENT) { Runnable { VoxClientHost.register() } }
    }
}
*///?}
