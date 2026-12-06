package lol.simeon.vox.mod.client.ui

import net.minecraft.network.chat.Component

/**
 * Live microphone level meter (dBFS mapped over [MIN_DB]..0) with a peak-hold tick and the voice
 * activation threshold drawn as a marker. Purely visual; the screen feeds it every frame.
 */
class VoxMeter(x: Int, y: Int, w: Int, h: Int) : VoxWidget(x, y, w, h, Component.literal("level")) {
    var levelDb: Float = MIN_DB
    var thresholdDb: Float? = null
    var gateOpen: Boolean = false
    private var smooth = 0.0
    private var peak = 0.0
    private var peakAge = 0.0

    init {
        active = false
    }

    private fun norm(db: Float): Double = ((db - MIN_DB) / -MIN_DB).toDouble().coerceIn(0.0, 1.0)

    override fun paint(p: Painter, mouseX: Int, mouseY: Int) {
        val target = norm(levelDb)
        smooth += (target - smooth) * if (target > smooth) 0.5 else 0.12
        if (smooth >= peak) { peak = smooth; peakAge = 0.0 } else { peakAge += 1.0; if (peakAge > 40) peak -= 0.01 }
        peak = peak.coerceIn(0.0, 1.0)

        p.roundRect(x, y, width, height, VoxTheme.TRACK)
        val segments = width / 4
        val lit = (segments * smooth).toInt()
        for (i in 0 until segments) {
            val frac = i.toDouble() / segments
            val color = when {
                i >= lit -> VoxTheme.PANEL_LIGHT
                frac > 0.9 -> VoxTheme.DANGER
                frac > 0.72 -> VoxTheme.WARN
                gateOpen -> VoxTheme.OK
                else -> VoxTheme.ACCENT
            }
            p.fill(x + 2 + i * 4, y + 2, 3, height - 4, color)
        }
        val peakX = x + 2 + (peak * (width - 4)).toInt()
        p.fill(peakX.coerceAtMost(x + width - 3), y + 1, 1, height - 2, VoxTheme.TEXT)
        thresholdDb?.let {
            val tx = x + 2 + (norm(it) * (width - 4)).toInt()
            p.fill(tx, y - 2, 1, height + 4, VoxTheme.TEXT_DIM)
            p.fill(tx - 1, y - 2, 3, 1, VoxTheme.TEXT_DIM)
        }
    }

    companion object {
        const val MIN_DB = -60f
    }
}
