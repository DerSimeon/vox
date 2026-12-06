package lol.simeon.vox.mod.client.ui

import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** Track with accent fill and knob; the value is printed right of the track. Used inside settings rows. */
class VoxSlider(
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    label: Component,
    initial: Double,
    private val format: (Double) -> String,
    private val onChange: (Double) -> Unit,
) : VoxWidget(x, y, w, h, label) {
    /** 0..1 */
    var value: Double = initial.coerceIn(0.0, 1.0)
        private set

    override fun paint(p: Painter, mouseX: Int, mouseY: Int) {
        // no card: the slider lives inside a settings row; label/value are drawn by the row
        val trackX = x
        val trackW = width - 8
        val trackY = y + height / 2 - 1
        p.roundRect(trackX, trackY, trackW, 3, VoxTheme.TRACK)
        val fillW = (trackW * value).toInt()
        p.roundRect(trackX, trackY, fillW, 3, VoxTheme.mix(VoxTheme.ACCENT_DIM, VoxTheme.ACCENT, 0.5 + 0.5 * hoverAmount))
        val knobX = trackX + fillW - 3
        p.roundRect(knobX, trackY - 3, 7, 9, VoxTheme.mix(VoxTheme.TEXT, 0xFFFFFFFF.toInt(), hoverAmount))
        p.textRight(format(value), x + width + VALUE_W, y + (height - p.lineHeight) / 2 + 1, textColor)
    }

    private fun setFromMouse(mouseX: Double) {
        val trackX = x
        val trackW = width - 8
        val v = ((mouseX - trackX) / trackW).coerceIn(0.0, 1.0)
        if (v != value) {
            value = v
            onChange(v)
        }
    }

    override fun onClick(event: MouseButtonEvent, doubleClick: Boolean) = setFromMouse(event.x())
    override fun onDrag(event: MouseButtonEvent, dragX: Double, dragY: Double) = setFromMouse(event.x())

    companion object {
        /** Space reserved right of the track for the value text. */
        const val VALUE_W = 44
    }
}
