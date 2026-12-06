package lol.simeon.vox.mod.client.ui

import net.minecraft.client.Minecraft

//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor as Graphics
//?} else {
/*import net.minecraft.client.gui.GuiGraphics as Graphics
*///?}

/**
 * The only place that touches the version-specific 2D drawing API. Everything Vox draws (HUD, watermark,
 * custom widgets) goes through these few primitives, so 1.21.x and 26.x share one rendering code base.
 */
class Painter(val g: Graphics) {
    private val font get() = Minecraft.getInstance().font
    val lineHeight: Int get() = font.lineHeight

    fun fill(x: Int, y: Int, w: Int, h: Int, argb: Int) {
        if (w <= 0 || h <= 0) return
        g.fill(x, y, x + w, y + h, argb)
    }

    /** Vertical gradient from [top] to [bottom]. */
    fun gradient(x: Int, y: Int, w: Int, h: Int, top: Int, bottom: Int) {
        if (w <= 0 || h <= 0) return
        g.fillGradient(x, y, x + w, y + h, top, bottom)
    }

    /** Filled rectangle with the corner pixels left out: reads as a rounded card at GUI scale. */
    fun roundRect(x: Int, y: Int, w: Int, h: Int, argb: Int) {
        if (w < 4 || h < 4) return fill(x, y, w, h, argb)
        fill(x + 1, y, w - 2, h, argb)
        fill(x, y + 1, 1, h - 2, argb)
        fill(x + w - 1, y + 1, 1, h - 2, argb)
    }

    /** 1 px rounded frame (corners left out). */
    fun roundFrame(x: Int, y: Int, w: Int, h: Int, argb: Int) {
        fill(x + 1, y, w - 2, 1, argb)
        fill(x + 1, y + h - 1, w - 2, 1, argb)
        fill(x, y + 1, 1, h - 2, argb)
        fill(x + w - 1, y + 1, 1, h - 2, argb)
    }

    /** 1 px frame. */
    fun frame(x: Int, y: Int, w: Int, h: Int, argb: Int) {
        fill(x, y, w, 1, argb)
        fill(x, y + h - 1, w, 1, argb)
        fill(x, y, 1, h, argb)
        fill(x + w - 1, y, 1, h, argb)
    }

    fun text(s: String, x: Int, y: Int, argb: Int, shadow: Boolean = true) {
        //? if >=26.1 {
        g.text(font, s, x, y, argb, shadow)
        //?} else {
        /*g.drawString(font, s, x, y, argb, shadow)
        *///?}
    }

    fun textCentered(s: String, cx: Int, y: Int, argb: Int, shadow: Boolean = true) =
        text(s, cx - width(s) / 2, y, argb, shadow)

    fun textRight(s: String, right: Int, y: Int, argb: Int, shadow: Boolean = true) =
        text(s, right - width(s), y, argb, shadow)

    fun width(s: String): Int = font.width(s)

    /** Ellipsises [s] so it fits into [maxWidth] px. */
    fun clipText(s: String, maxWidth: Int): String {
        if (width(s) <= maxWidth) return s
        var cut = s
        while (cut.isNotEmpty() && width("$cut…") > maxWidth) cut = cut.dropLast(1)
        return "$cut…"
    }

    /** Runs [block] with the drawing matrix translated to ([x], [y]) and scaled by [scale]. */
    inline fun scaled(x: Float, y: Float, scale: Float, block: () -> Unit) {
        g.pose().pushMatrix()
        g.pose().translate(x, y)
        g.pose().scale(scale, scale)
        try {
            block()
        } finally {
            g.pose().popMatrix()
        }
    }

    inline fun clipped(x: Int, y: Int, w: Int, h: Int, block: () -> Unit) {
        g.enableScissor(x, y, x + w, y + h)
        try {
            block()
        } finally {
            g.disableScissor()
        }
    }
}
