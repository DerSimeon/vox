package lol.simeon.vox.mod.client.ui

import kotlin.math.abs

/**
 * The "VOX" wordmark: chunky custom glyphs (not the Minecraft font) with a violet-to-cyan gradient, a
 * shimmer sweeping through every few seconds, a soft glow and a breathing underline.
 */
object VoxBrand {
    private val GLYPHS = listOf(
        listOf("#...#", "#...#", "#...#", "#...#", ".#.#.", ".#.#.", "..#.."), // V
        listOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."), // O
        listOf("#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"), // X
    )
    private const val GLYPH_W = 5
    private const val GLYPH_H = 7
    private const val GAP = 1

    /** Width in pixels at [scale]. */
    fun width(scale: Int): Int = (GLYPHS.size * GLYPH_W + (GLYPHS.size - 1) * GAP) * scale
    fun height(scale: Int): Int = GLYPH_H * scale + scale + 2

    fun draw(p: Painter, x: Int, y: Int, scale: Int) {
        val t = VoxTheme.now()
        val totalCols = GLYPHS.size * GLYPH_W + (GLYPHS.size - 1) * GAP
        // shimmer band position sweeps -0.3..1.3 across the (col + row) diagonal every 3.5 s
        val sweep = ((t % 3.5) / 3.5) * 1.6 - 0.3
        // glow: two translucent copies offset by one pixel
        val glow = VoxTheme.withAlpha(VoxTheme.accent(1.0), 0.18 + 0.08 * VoxTheme.pulse(2.0))
        for (dx in -1..1) for (dy in -1..1) {
            if (dx == 0 && dy == 0) continue
            glyphs(p, x + dx, y + dy, scale) { _, _ -> glow }
        }
        glyphs(p, x, y, scale) { col, row ->
            val vertical = row.toDouble() / (GLYPH_H - 1)
            var color = VoxTheme.mix(VoxTheme.accent(0.0), VoxTheme.accent(2.0), vertical)
            val diag = (col + row).toDouble() / (totalCols + GLYPH_H)
            val d = abs(diag - sweep)
            if (d < 0.09) color = VoxTheme.mix(color, 0xFFFFFFFF.toInt(), (1.0 - d / 0.09) * 0.85)
            color
        }
        // breathing underline with a travelling highlight
        val lineY = y + GLYPH_H * scale + 2
        val w = width(scale)
        p.fill(x, lineY, w, 1, VoxTheme.withAlpha(VoxTheme.accent(0.5), 0.35))
        val hi = ((t % 2.6) / 2.6 * (w + 12)).toInt() - 6
        for (i in 0 until 12) {
            val px = x + hi + i
            if (px < x || px >= x + w) continue
            val a = 1.0 - abs(i - 6) / 6.0
            p.fill(px, lineY, 1, 1, VoxTheme.withAlpha(0xFFFFFFFF.toInt(), a * 0.9))
        }
    }

    private inline fun glyphs(p: Painter, x: Int, y: Int, scale: Int, color: (col: Int, row: Int) -> Int) {
        var colOffset = 0
        for (glyph in GLYPHS) {
            for (row in 0 until GLYPH_H) {
                val line = glyph[row]
                for (col in 0 until GLYPH_W) {
                    if (line[col] != '#') continue
                    p.fill(x + (colOffset + col) * scale, y + row * scale, scale, scale, color(colOffset + col, row))
                }
            }
            colOffset += GLYPH_W + GAP
        }
    }
}
