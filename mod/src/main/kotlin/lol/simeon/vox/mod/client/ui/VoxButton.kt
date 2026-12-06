package lol.simeon.vox.mod.client.ui

import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** Flat button. [primary] buttons get a filled accent gradient, secondary ones a panel with accent border. */
class VoxButton(
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    message: Component,
    private val primary: Boolean = false,
    private val icon: PixelIcons? = null,
    private val onPress: (VoxButton) -> Unit,
) : VoxWidget(x, y, w, h, message) {
    /** Optional right-aligned hint (e.g. member count). */
    var trailing: String = ""

    override fun paint(p: Painter, mouseX: Int, mouseY: Int) {
        if (primary && active) {
            p.roundRect(x, y, width, height, VoxTheme.brighten(VoxTheme.ACCENT, 0.9 + 0.2 * hoverAmount))
            p.roundFrame(x, y, width, height, VoxTheme.withAlpha(0xFFFFFFFF.toInt(), 0.12 + 0.2 * hoverAmount))
        } else {
            surface(p)
        }
        val color = if (primary && active) 0xFFFFFFFF.toInt() else textColor
        var textX = x + 8
        if (icon != null) {
            icon.draw(p, x + 6, y + (height - icon.size) / 2, 1, color)
            textX += icon.size + 4
        }
        val label = message.string
        if (icon == null && trailing.isEmpty()) {
            p.textCentered(label, x + width / 2, y + (height - p.lineHeight) / 2 + 1, color, shadow = true)
        } else {
            p.text(label, textX, y + (height - p.lineHeight) / 2 + 1, color, shadow = true)
        }
        if (trailing.isNotEmpty()) p.textRight(trailing, x + width - 8, y + (height - p.lineHeight) / 2 + 1, VoxTheme.TEXT_DIM)
    }

    override fun onClick(event: MouseButtonEvent, doubleClick: Boolean) = onPress(this)
}
