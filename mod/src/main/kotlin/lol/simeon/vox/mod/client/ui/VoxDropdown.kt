package lol.simeon.vox.mod.client.ui

import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/**
 * Select box. The closed state is a card showing the current value; the open list is painted by the owning
 * screen through [paintPopup] (so it draws above every other widget) and receives clicks via [popupClick].
 */
class VoxDropdown<T>(
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    private val values: List<T>,
    initial: T,
    private val display: (T) -> String,
    private val onChange: (T) -> Unit,
) : VoxWidget(x, y, w, h, Component.literal(display(initial))) {
    var open: Boolean = false
        private set
    private var index = values.indexOf(initial).coerceAtLeast(0)
    val value: T get() = values[index]

    private val rowH = 14
    private val maxRows = 6
    private var scroll = 0

    override fun paint(p: Painter, mouseX: Int, mouseY: Int) {
        surface(p)
        p.text(p.clipText(display(value), width - 24), x + 8, y + (height - p.lineHeight) / 2 + 1, textColor)
        // chevron
        val cx = x + width - 12
        val cy = y + height / 2 - 1
        val chevron = VoxTheme.mix(VoxTheme.TEXT_DIM, VoxTheme.ACCENT, hoverAmount)
        if (open) {
            p.fill(cx - 3, cy + 1, 7, 1, chevron); p.fill(cx - 2, cy, 5, 1, chevron); p.fill(cx - 1, cy - 1, 3, 1, chevron)
        } else {
            p.fill(cx - 3, cy - 1, 7, 1, chevron); p.fill(cx - 2, cy, 5, 1, chevron); p.fill(cx - 1, cy + 1, 3, 1, chevron)
        }
    }

    private fun popupHeight() = minOf(values.size, maxRows) * rowH + 4

    fun paintPopup(p: Painter, mouseX: Int, mouseY: Int) {
        if (!open) return
        val px = x
        val py = y + height + 2
        val pw = width
        val ph = popupHeight()
        p.roundRect(px + 1, py + 2, pw, ph, VoxTheme.SHADOW)
        p.roundRect(px, py, pw, ph, VoxTheme.PANEL_LIGHT)
        p.roundFrame(px, py, pw, ph, VoxTheme.BORDER_LIGHT)
        val visible = values.drop(scroll).take(maxRows)
        visible.forEachIndexed { i, v ->
            val ry = py + 2 + i * rowH
            val hovered = mouseX >= px && mouseX < px + pw && mouseY >= ry && mouseY < ry + rowH
            val selected = scroll + i == index
            if (hovered) p.fill(px + 1, ry, pw - 2, rowH, VoxTheme.SURFACE_HOVER)
            if (selected) p.fill(px + 1, ry + 2, 2, rowH - 4, VoxTheme.ACCENT)
            val color = if (selected) VoxTheme.TEXT else VoxTheme.TEXT_DIM
            p.text(p.clipText(display(v), pw - 16), px + 8, ry + (rowH - p.lineHeight) / 2 + 1, color)
        }
        if (values.size > maxRows) {
            val trackH = ph - 4
            val thumbH = (trackH * maxRows / values.size).coerceAtLeast(6)
            val thumbY = py + 2 + (trackH - thumbH) * scroll / (values.size - maxRows)
            p.fill(px + pw - 3, thumbY, 2, thumbH, VoxTheme.BORDER_LIGHT)
        }
    }

    /** @return true if the click was inside the open popup (consumed). */
    fun popupClick(mouseX: Double, mouseY: Double): Boolean {
        if (!open) return false
        val py = y + height + 2
        val inside = mouseX >= x && mouseX < x + width && mouseY >= py && mouseY < py + popupHeight()
        if (inside) {
            val row = ((mouseY - py - 2) / rowH).toInt()
            val i = scroll + row
            if (i in values.indices) {
                index = i
                onChange(value)
            }
        }
        open = false
        return inside
    }

    fun popupScroll(mouseX: Double, mouseY: Double, delta: Double): Boolean {
        if (!open || values.size <= maxRows) return false
        val py = y + height + 2
        if (mouseX < x || mouseX >= x + width || mouseY < py || mouseY >= py + popupHeight()) return false
        scroll = (scroll - delta.toInt()).coerceIn(0, values.size - maxRows)
        return true
    }

    fun close() {
        open = false
    }

    override fun onClick(event: MouseButtonEvent, doubleClick: Boolean) {
        open = !open
        if (open) scroll = (index - 2).coerceIn(0, (values.size - maxRows).coerceAtLeast(0))
    }
}
