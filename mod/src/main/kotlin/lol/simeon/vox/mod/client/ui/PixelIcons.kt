package lol.simeon.vox.mod.client.ui

/**
 * Tiny pixel-art icons drawn with rectangles, so they need no textures and look identical on every
 * Minecraft version. Each bitmap row is a string, `#` = pixel.
 */
enum class PixelIcons(private val rows: List<String>) {
    MIC(
        listOf(
            "...###...",
            "...###...",
            "...###...",
            "...###...",
            ".#.###.#.",
            ".#.....#.",
            "..#####..",
            "....#....",
            "...###...",
        ),
    ),
    HEADPHONES(
        listOf(
            "...###...",
            "..#...#..",
            ".#.....#.",
            ".#.....#.",
            "##.....##",
            "##.....##",
            "##.....##",
            ".........",
            ".........",
        ),
    ),
    SPEAKER(
        listOf(
            "....#....",
            "...##..#.",
            ".####.#.#",
            "#####.#.#",
            "#####.#.#",
            ".####.#.#",
            "...##..#.",
            "....#....",
            ".........",
        ),
    ),
    GROUP(
        listOf(
            "..#...#..",
            ".###.###.",
            "..#...#..",
            ".........",
            ".##...##.",
            "####.####",
            "####.####",
            ".........",
            ".........",
        ),
    ),
    WARN(
        listOf(
            "....#....",
            "...###...",
            "...#.#...",
            "..##.##..",
            "..#####..",
            ".###.###.",
            ".#######.",
            "#########",
            ".........",
        ),
    ),
    LINK(
        listOf(
            ".........",
            "..##.....",
            ".#..#....",
            ".#..###..",
            "..##...#.",
            "....#..#.",
            ".....##..",
            ".........",
            ".........",
        ),
    );

    val size: Int get() = rows.size

    fun draw(p: Painter, x: Int, y: Int, scale: Int, argb: Int) {
        rows.forEachIndexed { r, row ->
            var c = 0
            while (c < row.length) {
                if (row[c] != '#') { c++; continue }
                var run = 1
                while (c + run < row.length && row[c + run] == '#') run++
                p.fill(x + c * scale, y + r * scale, run * scale, scale, argb)
                c += run
            }
        }
    }

    companion object {
        /** Diagonal "not allowed" slash across an icon of [size] px. */
        fun slash(p: Painter, x: Int, y: Int, size: Int, argb: Int) {
            val thickness = (size / 8).coerceAtLeast(2)
            for (i in 0 until size - thickness) {
                p.fill(x + i, y + size - thickness - i, thickness, thickness, argb)
            }
        }
    }
}
