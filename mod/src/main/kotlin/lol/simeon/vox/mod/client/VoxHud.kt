package lol.simeon.vox.mod.client

import lol.simeon.vox.client.ConnectionState
import lol.simeon.vox.client.TalkTarget
import lol.simeon.vox.client.VoiceClient
import lol.simeon.vox.mod.client.call.CallWindow
import lol.simeon.vox.mod.client.ui.Painter
import lol.simeon.vox.mod.client.ui.PixelIcons
import lol.simeon.vox.mod.client.ui.VoxBrand
import lol.simeon.vox.mod.client.ui.VoxTheme
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.language.I18n

//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor as Graphics
//?} else {
/*import net.minecraft.client.gui.GuiGraphics as Graphics
*///?}

/**
 * Top-left overlay, pinned to the corner at every window size: the animated VOX wordmark, the player's
 * own voice state as an icon + label, and (if server and client allow it) who is speaking right now.
 */
object VoxHud {
    private const val BRAND_SCALE = 3
    private const val ICON_SCALE = 2
    private const val MARGIN = 8

    private class Status(val icon: PixelIcons, val slash: Boolean, val color: Int, val label: String)

    fun render(graphics: Graphics) {
        val cfg = VoxClientHost.config
        val mc = Minecraft.getInstance()
        if (mc.player == null) return
        //? if >=26.1 {
        if (mc.gui.hud.isHidden) return
        //?} else {
        /*if (mc.options.hideGui) return
        *///?}
        val p = Painter(graphics)
        // Not part of the optional overlay: a call must be visible to be answered.
        CallWindow.render(p, graphics.guiWidth(), graphics.guiHeight())
        if (!cfg.showHud) return
        val client = VoxClientHost.client
        var y = MARGIN

        if (cfg.showWatermark) {
            VoxBrand.draw(p, MARGIN, y, BRAND_SCALE)
            y += VoxBrand.height(BRAND_SCALE) + 6
        }

        val status = status(client) ?: return
        val iconSize = status.icon.size * ICON_SCALE
        status.icon.draw(p, MARGIN, y, ICON_SCALE, status.color)
        if (status.slash) PixelIcons.slash(p, MARGIN, y, iconSize, VoxTheme.DANGER)
        val textY = y + (iconSize - p.lineHeight) / 2
        p.text(status.label, MARGIN + iconSize + 5, textY, status.color)
        if (client.talkTarget == TalkTarget.GROUP_ONLY && client.state == ConnectionState.CONNECTED) {
            val tagX = MARGIN + iconSize + 5 + p.width(status.label) + 6
            PixelIcons.GROUP.draw(p, tagX, textY, 1, VoxTheme.TEXT_DIM)
            p.text(I18n.get("vox.hud.group_only"), tagX + PixelIcons.GROUP.size + 3, textY, VoxTheme.TEXT_DIM)
        }
        y += iconSize + 5

        val allowSpeakers = cfg.showSpeakers && (client.settings?.showSpeakers ?: true)
        if (!allowSpeakers || client.deafened) return
        for ((id, stream) in client.speakers) {
            if (!stream.active) continue
            val pulse = 0.7 + 0.3 * VoxTheme.pulse(0.6)
            PixelIcons.SPEAKER.draw(p, MARGIN + 2, y, 1, VoxTheme.brighten(VoxTheme.OK, pulse))
            p.text(client.roster.name(id), MARGIN + 2 + PixelIcons.SPEAKER.size + 4, y, VoxTheme.TEXT)
            y += p.lineHeight + 2
        }
    }

    private fun status(client: VoiceClient): Status? = when {
        client.state == ConnectionState.DISCONNECTED -> null
        client.state == ConnectionState.FAILED -> Status(PixelIcons.WARN, false, VoxTheme.DANGER, I18n.get("vox.hud.failed"))
        client.state != ConnectionState.CONNECTED -> Status(PixelIcons.LINK, false, VoxTheme.TEXT_DIM, I18n.get("vox.hud.connecting"))
        client.deafened -> Status(PixelIcons.HEADPHONES, true, VoxTheme.WARN, I18n.get("vox.hud.deafened"))
        client.microphoneMuted -> Status(PixelIcons.MIC, true, VoxTheme.DANGER, I18n.get("vox.hud.muted"))
        client.isTransmitting -> {
            val glow = VoxTheme.brighten(VoxTheme.OK, 0.8 + 0.2 * VoxTheme.pulse(0.8))
            Status(PixelIcons.MIC, false, glow, I18n.get("vox.hud.talking"))
        }
        else -> Status(PixelIcons.MIC, false, VoxTheme.TEXT_DIM, I18n.get("vox.hud.idle"))
    }
}
