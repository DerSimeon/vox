package lol.simeon.vox.core.occlusion

/**
 * Thread-safe access to per-block sound dampening. Implemented by the platform on top of a chunk snapshot
 * cache; called from the voice thread, so it must never touch live world objects directly.
 */
fun interface BlockSampler {
    /** @return dampening in 0..1 for the block at the given position (0 = air / transparent, 1 = solid wall). */
    fun dampening(world: String, x: Int, y: Int, z: Int): Float

    companion object {
        val AIR = BlockSampler { _, _, _, _ -> 0f }
    }
}
