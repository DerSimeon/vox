package lol.simeon.vox.mod.client.ui

import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** Pill switch; the knob slides. Sized by the caller (e.g. 24x12). */
class VoxToggle(
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    label: Component,
    initial: Boolean,
    private val onChange: (Boolean) -> Unit,
) : VoxWidget(x, y, w, h, label) {
    var value: Boolean = initial
        private set
    private var knob = if (initial) 1.0 else 0.0

    override fun paint(p: Painter, mouseX: Int, mouseY: Int) {
        // pill switch only; the label is drawn by the settings row
        knob += ((if (value) 1.0 else 0.0) - knob) * 0.25
        val pillW = width
        val pillH = height
        val on = VoxTheme.ACCENT
        p.roundRect(x, y, pillW, pillH, VoxTheme.mix(VoxTheme.TRACK, on, knob))
        p.roundFrame(x, y, pillW, pillH, VoxTheme.mix(VoxTheme.BORDER_LIGHT, VoxTheme.brighten(on, 1.2), knob))
        val kx = x + 2 + ((pillW - 4 - (pillH - 4)) * knob).toInt()
        p.roundRect(kx, y + 2, pillH - 4, pillH - 4, VoxTheme.mix(VoxTheme.TEXT_DIM, 0xFFFFFFFF.toInt(), knob))
    }

    override fun onClick(event: MouseButtonEvent, doubleClick: Boolean) {
        value = !value
        onChange(value)
    }
}
