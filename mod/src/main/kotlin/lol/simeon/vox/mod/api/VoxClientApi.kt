package lol.simeon.vox.mod.api

import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.BooleanSupplier

/**
 * Client-side hooks for other mods. Stable API: only this class, nothing else in the mod.
 *
 * ```java
 * VoxClientApi.addTalkTrigger(() -> radioKey.isDown());
 * ```
 */
object VoxClientApi {
    private val triggers = CopyOnWriteArrayList<BooleanSupplier>()

    /**
     * While any trigger returns true, the microphone sends, in push-to-talk and voice-activation mode alike
     * (e.g. a radio key). Polled on the client thread every tick; must be cheap and must not throw.
     */
    @JvmStatic
    fun addTalkTrigger(trigger: BooleanSupplier) { triggers += trigger }

    @JvmStatic
    fun removeTalkTrigger(trigger: BooleanSupplier) { triggers -= trigger }

    internal fun anyTriggerActive(): Boolean = triggers.any { runCatching { it.asBoolean }.getOrDefault(false) }
}
