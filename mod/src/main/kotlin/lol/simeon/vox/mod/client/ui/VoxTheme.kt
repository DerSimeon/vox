package lol.simeon.vox.mod.client.ui

import kotlin.math.PI
import kotlin.math.sin

/** Colours and small colour helpers for Vox's own look (not vanilla grey). */
object VoxTheme {
    const val ACCENT_A = 0xFF7C5CFF.toInt() // violet (wordmark only)
    const val ACCENT_B = 0xFF4FD1FF.toInt() // cyan (wordmark only)

    /** Single UI accent; the animated violet/cyan drift is reserved for the wordmark. */
    const val ACCENT = 0xFF5B8CFF.toInt()
    const val ACCENT_DIM = 0xFF3A5DB8.toInt()
    const val SURFACE = 0xFF171C26.toInt()
    const val SURFACE_HOVER = 0xFF1F2633.toInt()
    const val SHADOW = 0x66000000
    const val BG = 0xF00F1218.toInt()
    const val PANEL = 0xF5151A23.toInt()
    const val PANEL_LIGHT = 0xFF1C2230.toInt()
    const val BORDER = 0xFF2A3140.toInt()
    const val BORDER_LIGHT = 0xFF3A4356.toInt()
    const val TEXT = 0xFFE6E9F0.toInt()
    const val TEXT_DIM = 0xFF8B93A7.toInt()
    const val TEXT_DARK = 0xFF0F1218.toInt()
    const val OK = 0xFF4ADE80.toInt()
    const val WARN = 0xFFFBBF24.toInt()
    const val DANGER = 0xFFF87171.toInt()
    const val TRACK = 0xFF232A38.toInt()

    /** Seconds since start, for animations. */
    fun now(): Double = System.nanoTime() / 1_000_000_000.0

    /** Accent colour drifting between violet and cyan over time (phase-shifted per [offset]). */
    fun accent(offset: Double = 0.0): Int = mix(ACCENT_A, ACCENT_B, (sin(now() * 0.9 + offset) + 1.0) / 2.0)

    fun mix(a: Int, b: Int, t: Double): Int {
        val k = t.coerceIn(0.0, 1.0)
        fun ch(shift: Int): Int {
            val from = (a shr shift) and 0xFF
            val to = (b shr shift) and 0xFF
            return (from + (to - from) * k).toInt().coerceIn(0, 255)
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun withAlpha(argb: Int, alpha: Double): Int =
        ((alpha.coerceIn(0.0, 1.0) * 255).toInt() shl 24) or (argb and 0xFFFFFF)

    fun brighten(argb: Int, f: Double): Int {
        fun ch(shift: Int) = (((argb shr shift) and 0xFF) * f).toInt().coerceIn(0, 255)
        return (argb and 0xFF000000.toInt()) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** 0..1 pulse with period [seconds]. */
    fun pulse(seconds: Double, phase: Double = 0.0): Double = (sin(now() * 2 * PI / seconds + phase) + 1.0) / 2.0
}
