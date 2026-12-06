package lol.simeon.vox.paper

import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.api.Pose
import org.bukkit.entity.Player
import java.util.concurrent.ConcurrentHashMap

/**
 * Publishes every player's eye position once per tick from that player's own entity scheduler (Folia:
 * the owning region thread) into a concurrent map that the voice tick reads. No cross-region access.
 */
class PositionTracker(private val plugin: VoxPlugin) {
    private val poses = ConcurrentHashMap<ParticipantId, Pose>()
    private val tasks = ConcurrentHashMap<ParticipantId, ScheduledTask>()

    fun track(player: Player, id: ParticipantId) {
        val task = player.scheduler.runAtFixedRate(
            plugin,
            { _ ->
                if (player.isDead) {
                    poses.remove(id)
                } else {
                    val eye = player.eyeLocation
                    poses[id] = Pose(player.world.key.toString(), eye.x, eye.y, eye.z, eye.yaw, eye.pitch)
                }
            },
            { poses.remove(id) },
            1L,
            1L,
        )
        if (task != null) tasks[id] = task else poses.remove(id)
    }

    fun untrack(id: ParticipantId) {
        tasks.remove(id)?.cancel()
        poses.remove(id)
    }

    fun snapshot(): Map<ParticipantId, Pose> = HashMap(poses)

    fun clear() {
        tasks.values.forEach { it.cancel() }
        tasks.clear()
        poses.clear()
    }
}
