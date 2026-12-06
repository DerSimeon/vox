package lol.simeon.vox.mod.server

import lol.simeon.vox.core.occlusion.BlockSampler
import lol.simeon.vox.core.occlusion.MaterialTable
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.chunk.LevelChunk
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

/**
 * Thread-safe block dampening lookups for the voice thread, backed by per-chunk samples that are built and
 * refreshed on the server thread. Unknown chunks read as air (no occlusion) until sampled.
 *
 * Only a vertical slice around player eye level is sampled to keep memory small: 16 x 16 x (2 * halfHeight)
 * bytes per chunk.
 */
class BlockDampeningCache(
    private val materials: MaterialTable,
    private val halfHeight: Int,
    private val refreshTicks: Int,
    private val radiusBlocks: Double,
) : BlockSampler {
    private data class Key(val world: String, val cx: Int, val cz: Int)

    private class Sample(val minY: Int, val height: Int, val data: ByteArray, @Volatile var builtTick: Int) {
        fun get(x: Int, y: Int, z: Int): Float {
            val dy = y - minY
            if (dy < 0 || dy >= height) return 0f
            val idx = (dy * 16 + (z and 15)) * 16 + (x and 15)
            return (data[idx].toInt() and 0xFF) / 255f
        }
    }

    private val samples = ConcurrentHashMap<Key, Sample>()
    private val stale = ConcurrentHashMap.newKeySet<Key>()

    @Volatile
    var buildsPerTick = 6

    override fun dampening(world: String, x: Int, y: Int, z: Int): Float =
        samples[Key(world, x shr 4, z shr 4)]?.get(x, y, z) ?: 0f

    /** Server thread: (re)build samples around every player, a few chunks per tick. */
    fun tick(server: MinecraftServer) {
        val now = server.tickCount
        var budget = buildsPerTick
        val radius = ceil(radiusBlocks / 16.0).toInt() + 1
        val wanted = HashSet<Key>()
        for (player in server.playerList.players) {
            val level = player.level()
            val world = level.dimension().identifier().toString()
            val pcx = player.blockX shr 4
            val pcz = player.blockZ shr 4
            val eyeY = player.eyeY.toInt()
            for (dx in -radius..radius) for (dz in -radius..radius) {
                val key = Key(world, pcx + dx, pcz + dz)
                if (!wanted.add(key)) continue
                val existing = samples[key]
                val needs = existing == null || key in stale || now - existing.builtTick > refreshTicks ||
                    eyeY - halfHeight < existing.minY || eyeY + halfHeight > existing.minY + existing.height
                if (!needs || budget <= 0) continue
                val chunk = level.chunkSource.getChunkNow(key.cx, key.cz) ?: continue
                samples[key] = build(level, chunk, eyeY, now)
                stale.remove(key)
                budget--
            }
        }
        // Drop chunks nobody is near any more.
        if (now % 200 == 0) samples.keys.retainAll(wanted)
    }

    /** Mark a chunk for re-sampling (block placed/broken). Any thread. */
    fun invalidate(world: String, x: Int, z: Int) {
        stale += Key(world, x shr 4, z shr 4)
    }

    fun clear() {
        samples.clear()
        stale.clear()
    }

    private fun build(level: ServerLevel, chunk: LevelChunk, centerY: Int, now: Int): Sample {
        val minY = maxOf(level.minY, centerY - halfHeight)
        val maxY = minOf(level.maxY, centerY + halfHeight)
        val height = (maxY - minY + 1).coerceAtLeast(1)
        val data = ByteArray(16 * 16 * height)
        val pos = BlockPos.MutableBlockPos()
        val baseX = chunk.pos.minBlockX
        val baseZ = chunk.pos.minBlockZ
        var idx = 0
        for (dy in 0 until height) {
            val y = minY + dy
            for (z in 0 until 16) for (x in 0 until 16) {
                val state = chunk.getBlockState(pos.set(baseX + x, y, baseZ + z))
                val d = if (state.isAir) 0f else {
                    val id = BuiltInRegistries.BLOCK.getKey(state.block).toString()
                    //? if >=26.3 {
                    /*materials.dampening(id, state.isSolid)
                    *///?} else {
                    materials.dampening(id, state.blocksMotion())
                    //?}
                }
                data[idx++] = (d * 255f).toInt().coerceIn(0, 255).toByte()
            }
        }
        return Sample(minY, height, data, now)
    }
}
