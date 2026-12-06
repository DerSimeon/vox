package lol.simeon.vox.core.occlusion

/**
 * Maps block identifiers ("minecraft:stone") to dampening values. Platforms look up the block at a
 * position, then this table; anything unknown falls back to [solidDefault] (for solid blocks) or 0.
 */
class MaterialTable(
    entries: Map<String, Float> = DEFAULTS,
    val solidDefault: Float = 0.6f,
) {
    @Volatile
    private var table: Map<String, Float> = entries.mapValues { it.value.coerceIn(0f, 1f) }

    val entries: Map<String, Float> get() = table

    operator fun get(blockId: String): Float? = table[blockId]

    /** Dampening for a block: explicit entry, else [solidDefault] if [solid], else 0. */
    fun dampening(blockId: String, solid: Boolean): Float = table[blockId] ?: if (solid) solidDefault else 0f

    fun set(blockId: String, dampening: Float) {
        table = table + (blockId to dampening.coerceIn(0f, 1f))
    }

    fun remove(blockId: String) {
        table = table - blockId
    }

    /** Replaces the whole table (config reload) while keeping this instance shared with samplers. */
    fun replaceAll(entries: Map<String, Float>) {
        table = entries.mapValues { it.value.coerceIn(0f, 1f) }
    }

    companion object {
        /** Sensible defaults; anything solid and unlisted uses [solidDefault]. */
        val DEFAULTS: Map<String, Float> = mapOf(
            "minecraft:glass" to 0.15f,
            "minecraft:glass_pane" to 0.1f,
            "minecraft:tinted_glass" to 0.3f,
            "minecraft:iron_bars" to 0.05f,
            "minecraft:oak_leaves" to 0.1f,
            "minecraft:water" to 0.5f,
            "minecraft:lava" to 0.6f,
            "minecraft:white_wool" to 0.9f,
            "minecraft:obsidian" to 1.0f,
            "minecraft:bedrock" to 1.0f,
            "minecraft:stone" to 0.7f,
            "minecraft:deepslate" to 0.8f,
            "minecraft:oak_planks" to 0.5f,
            "minecraft:oak_door" to 0.4f,
            "minecraft:iron_door" to 0.7f,
            "minecraft:cobblestone" to 0.7f,
            "minecraft:dirt" to 0.6f,
            "minecraft:grass_block" to 0.6f,
            "minecraft:sand" to 0.5f,
        )
    }
}
