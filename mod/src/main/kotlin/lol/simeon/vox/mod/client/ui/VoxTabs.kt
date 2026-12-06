package lol.simeon.vox.mod.client.ui

import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** Horizontal tab bar with an accent underline that slides to the selected tab. */
class VoxTabs(
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    private val tabs: List<String>,
    initial: Int,
    private val onSelect: (Int) -> Unit,
) : VoxWidget(x, y, w, h, Component.literal(tabs.joinToString())) {
    var selected: Int = initial
        private set
    private var indicator = initial.toDouble()

    private val tabWidth: Int get() = width / tabs.size

    override fun paint(p: Painter, mouseX: Int, mouseY: Int) {
        indicator += (selected - indicator) * 0.3
        p.fill(x, y + height - 1, width, 1, VoxTheme.BORDER)
        tabs.forEachIndexed { i, label ->
            val tx = x + i * tabWidth
            val hovered = active && mouseX >= tx && mouseX < tx + tabWidth && mouseY >= y && mouseY < y + height
            val color = when {
                i == selected -> VoxTheme.TEXT
                hovered -> VoxTheme.mix(VoxTheme.TEXT_DIM, VoxTheme.TEXT, 0.6)
                else -> VoxTheme.TEXT_DIM
            }
            p.textCentered(label.uppercase(), tx + tabWidth / 2, y + (height - p.lineHeight) / 2, color)
        }
        val ix = x + (indicator * tabWidth).toInt() + 8
        p.roundRect(ix, y + height - 2, tabWidth - 16, 2, VoxTheme.ACCENT)
    }

    override fun onClick(event: MouseButtonEvent, doubleClick: Boolean) {
        val i = ((event.x() - x) / tabWidth).toInt().coerceIn(0, tabs.size - 1)
        if (i != selected) {
            selected = i
            onSelect(i)
        }
    }
}
