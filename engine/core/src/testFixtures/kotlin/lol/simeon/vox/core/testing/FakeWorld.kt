package lol.simeon.vox.core.testing

import lol.simeon.vox.core.occlusion.BlockSampler

/** Voxel grid of dampening values for occlusion tests. */
class FakeWorld(val world: String = "overworld") : BlockSampler {
    private val blocks = HashMap<Triple<Int, Int, Int>, Float>()

    fun set(x: Int, y: Int, z: Int, dampening: Float) {
        blocks[Triple(x, y, z)] = dampening
    }

    /** Fills a wall plane x = [x] from y0..y1, z0..z1. */
    fun wallX(x: Int, y0: Int, y1: Int, z0: Int, z1: Int, dampening: Float) {
        for (y in y0..y1) for (z in z0..z1) set(x, y, z, dampening)
    }

    override fun dampening(world: String, x: Int, y: Int, z: Int): Float =
        if (world != this.world) 0f else blocks[Triple(x, y, z)] ?: 0f
}
