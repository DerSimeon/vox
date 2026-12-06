package lol.simeon.vox.mod.client.ui

import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.network.chat.Component

//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor as Graphics
//?} else {
/*import net.minecraft.client.gui.GuiGraphics as Graphics
*///?}

/**
 * Base class for Vox's own widgets: subclasses implement [paint] with a [Painter]; the version-specific
 * render entry point lives here once.
 */
abstract class VoxWidget(x: Int, y: Int, w: Int, h: Int, message: Component) : AbstractWidget(x, y, w, h, message) {
    /** Hover highlight, eased so it fades in and out instead of snapping. */
    protected var hoverAmount = 0.0
        private set
    private var lastFrame = VoxTheme.now()

    abstract fun paint(p: Painter, mouseX: Int, mouseY: Int)

    private fun frame(g: Graphics, mouseX: Int, mouseY: Int) {
        val now = VoxTheme.now()
        val dt = (now - lastFrame).coerceIn(0.0, 0.1)
        lastFrame = now
        val target = if (isHoveredOrFocused && active) 1.0 else 0.0
        hoverAmount += (target - hoverAmount) * (1 - Math.pow(0.001, dt))
        paint(Painter(g), mouseX, mouseY)
    }

    //? if >=26.1 {
    override fun extractWidgetRenderState(g: Graphics, mouseX: Int, mouseY: Int, partialTick: Float) = frame(g, mouseX, mouseY)
    //?} else {
    /*override fun renderWidget(g: Graphics, mouseX: Int, mouseY: Int, partialTick: Float) = frame(g, mouseX, mouseY)
    *///?}

    override fun updateWidgetNarration(output: NarrationElementOutput) = defaultButtonNarrationText(output)

    /** Standard Vox surface: rounded card, lighter on hover, accent border when focused/hovered. */
    protected fun surface(p: Painter, accent: Boolean = true) {
        val base = VoxTheme.mix(if (active) VoxTheme.SURFACE else VoxTheme.PANEL, VoxTheme.SURFACE_HOVER, hoverAmount)
        p.roundRect(x, y, width, height, base)
        val border = if (accent) VoxTheme.mix(VoxTheme.BORDER, VoxTheme.ACCENT, hoverAmount) else VoxTheme.BORDER
        p.roundFrame(x, y, width, height, border)
    }

    protected val textColor: Int get() = if (active) VoxTheme.TEXT else VoxTheme.TEXT_DIM
}
