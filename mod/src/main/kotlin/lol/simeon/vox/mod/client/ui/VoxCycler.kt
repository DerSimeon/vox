package lol.simeon.vox.mod.client.ui

import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** Label above, current value with `<` `>` arrows below. Left half of the widget goes back, right half forward. */
class VoxCycler<T>(
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    label: Component,
    private val values: List<T>,
    initial: T,
    private val display: (T) -> String,
    private val onChange: (T) -> Unit,
) : VoxWidget(x, y, w, h, label) {
    private var index = values.indexOf(initial).coerceAtLeast(0)
    val value: T get() = values[index]

    override fun paint(p: Painter, mouseX: Int, mouseY: Int) {
        surface(p)
        p.text(message.string, x + 8, y + 4, VoxTheme.TEXT_DIM)
        val valueY = y + height - p.lineHeight - 4
        val arrows = values.size > 1
        val arrowColor = VoxTheme.mix(VoxTheme.TEXT_DIM, VoxTheme.accent(0.0), hoverAmount)
        if (arrows) {
            p.text("<", x + 8, valueY, arrowColor)
            p.textRight(">", x + width - 8, valueY, arrowColor)
        }
        val text = p.clipText(display(value), width - 36)
        p.textCentered(text, x + width / 2, valueY, textColor)
    }

    override fun onClick(event: MouseButtonEvent, doubleClick: Boolean) {
        if (values.size < 2) return
        val forward = event.x() >= x + width / 2
        index = (index + (if (forward) 1 else values.size - 1)) % values.size
        onChange(value)
    }
}
