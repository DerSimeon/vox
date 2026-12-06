package lol.simeon.vox.paper

import lol.simeon.vox.api.Pose
import lol.simeon.vox.core.occlusion.BlockSampler
import lol.simeon.vox.core.occlusion.MaterialTable
import org.bukkit.Bukkit
import org.bukkit.ChunkSnapshot
import org.bukkit.NamespacedKey
import org.bukkit.World
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

/**
 * Folia-safe block dampening: chunk samples are built from [ChunkSnapshot]s on the region thread that owns
 * the chunk (via the region scheduler) and read lock-free by the voice thread. Unknown chunks read as air.
 */
class PaperDampeningCache(
    private val plugin: VoxPlugin,
    private val materials: MaterialTable,
    private val halfHeight: Int,
    private val refreshTicks: Int,
    private val radiusBlocks: Double,
) : BlockSampler {
    private data class Key(val world: String, val cx: Int, val cz: Int)

    private class Sample(val minY: Int, val height: Int, val data: ByteArray, val builtAt: Long) {
        fun get(x: Int, y: Int, z: Int): Float {
            val dy = y - minY
            if (dy < 0 || dy >= height) return 0f
            return (data[(dy * 16 + (z and 15)) * 16 + (x and 15)].toInt() and 0xFF) / 255f
        }
    }

    private val samples = ConcurrentHashMap<Key, Sample>()
    private val stale = ConcurrentHashMap.newKeySet<Key>()
    private val pending = ConcurrentHashMap.newKeySet<Key>()
    private val worlds = ConcurrentHashMap<String, World>()
    private var tick = 0L

    @Volatile
    var buildsPerTick = 6

    override fun dampening(world: String, x: Int, y: Int, z: Int): Float =
        samples[Key(world, x shr 4, z shr 4)]?.get(x, y, z) ?: 0f

    /** Voice-side tick (async scheduler): schedule missing/stale chunks around every player. */
    fun tick(poses: Collection<Pose>) {
        tick++
        val now = tick
        var budget = buildsPerTick
        val radius = ceil(radiusBlocks / 16.0).toInt() + 1
        val wanted = HashSet<Key>()
        for (pose in poses) {
            val world = worldFor(pose.world) ?: continue
            val pcx = pose.x.toInt() shr 4
            val pcz = pose.z.toInt() shr 4
            val eyeY = pose.y.toInt()
            for (dx in -radius..radius) for (dz in -radius..radius) {
                val key = Key(pose.world, pcx + dx, pcz + dz)
                if (!wanted.add(key)) continue
                val existing = samples[key]
                val needs = existing == null || key in stale || now - existing.builtAt > refreshTicks ||
                    eyeY - halfHeight < existing.minY || eyeY + halfHeight > existing.minY + existing.height
                if (!needs || budget <= 0 || !pending.add(key)) continue
                budget--
                schedule(world, key, eyeY, now)
            }
        }
        if (now % 200 == 0L) samples.keys.retainAll(wanted)
    }

    private fun schedule(world: World, key: Key, centerY: Int, now: Long) {
        Bukkit.getRegionScheduler().run(plugin, world, key.cx, key.cz) { _ ->
            try {
                if (world.isChunkLoaded(key.cx, key.cz)) {
                    val snapshot = world.getChunkAt(key.cx, key.cz).getChunkSnapshot(false, false, false)
                    samples[key] = build(world, snapshot, centerY, now)
                    stale.remove(key)
                }
            } finally {
                pending.remove(key)
            }
        }
    }

    fun invalidate(world: String, x: Int, z: Int) {
        stale += Key(world, x shr 4, z shr 4)
    }

    fun clear() {
        samples.clear()
        stale.clear()
        pending.clear()
    }

    private fun worldFor(key: String): World? =
        worlds[key] ?: NamespacedKey.fromString(key)?.let { Bukkit.getWorld(it) }?.also { worlds[key] = it }

    private fun build(world: World, snapshot: ChunkSnapshot, centerY: Int, now: Long): Sample {
        val minY = maxOf(world.minHeight, centerY - halfHeight)
        val maxY = minOf(world.maxHeight - 1, centerY + halfHeight)
        val height = (maxY - minY + 1).coerceAtLeast(1)
        val data = ByteArray(16 * 16 * height)
        var idx = 0
        for (dy in 0 until height) {
            val y = minY + dy
            for (z in 0 until 16) for (x in 0 until 16) {
                val material = snapshot.getBlockType(x, y, z)
                val d = if (material.isAir) 0f else materials.dampening(material.key.toString(), material.isSolid)
                data[idx++] = (d * 255f).toInt().coerceIn(0, 255).toByte()
            }
        }
        return Sample(minY, height, data, now)
    }
}
