package lol.simeon.vox.mod.client.call

import lol.simeon.vox.core.protocol.CallPhase
import lol.simeon.vox.mod.client.VoxClientHost
import lol.simeon.vox.mod.client.ui.Painter
import lol.simeon.vox.mod.client.ui.VoxTheme
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.language.I18n
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents

/** The phone in the bottom right corner while a call rings or runs. */
object CallWindow {
    private const val W = 92
    private const val H = 150
    private const val MARGIN = 8
    private const val HEADER = 26
    private const val FOOTER = 28
    private const val AVATAR_TICKS = 2
    private const val RING_TICKS = 30

    private var portrait: CallPortrait? = null
    private var phase = CallPhase.IDLE
    private var phaseSince = 0.0
    private var ticks = 0

    /** Once per client tick: ring, and show the peer what we look like. */
    fun tick(mc: Minecraft) {
        val now = VoxClientHost.client.call.phase
        if (now != phase) {
            phase = now
            phaseSince = VoxTheme.now()
            ticks = 0
        }
        when (now) {
            CallPhase.IDLE -> portrait = null
            CallPhase.INCOMING, CallPhase.OUTGOING -> if (ticks % RING_TICKS == 0) {
                mc.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, if (now == CallPhase.INCOMING) 1.2f else 0.7f))
            }
            CallPhase.ACTIVE -> if (ticks % AVATAR_TICKS == 0) VoxClientHost.sendAvatar(mc)
        }
        ticks++
    }

    /** Lets go of the level when leaving a server. */
    fun reset() {
        portrait = null
    }

    fun render(p: Painter, screenWidth: Int, screenHeight: Int) {
        val client = VoxClientHost.client
        val call = client.call
        val peer = call.peer?.let { client.roster.participant(it) } ?: return
        val x = screenWidth - W - MARGIN
        val y = screenHeight - H - MARGIN
        p.roundRect(x, y, W, H, VoxTheme.PANEL)
        p.roundFrame(x, y, W, H, VoxTheme.BORDER_LIGHT)

        val center = x + W / 2
        p.textCentered(p.clipText(peer.name, W - 10), center, y + 5, VoxTheme.TEXT)
        p.textCentered(statusText(call.phase), center, y + 15, if (call.phase == CallPhase.ACTIVE) VoxTheme.OK else VoxTheme.TEXT_DIM)

        val stream = client.speakers[peer.participant]?.takeIf { it.active }
        val uuid = peer.player
        val level = Minecraft.getInstance().level
        val pictureHeight = H - HEADER - FOOTER
        if (uuid != null && level != null) {
            val picture = portrait?.takeIf { it.shows(level, uuid) } ?: CallPortrait(level, uuid, peer.name).also { portrait = it }
            picture.draw(p, x + 4, y + HEADER, W - 8, pictureHeight, client.callAvatar, stream?.level ?: 0f)
        }
        if (stream != null) p.frame(x + 4, y + HEADER, W - 8, pictureHeight, VoxTheme.OK)

        val keysY = y + H - FOOTER + 6
        if (call.phase == CallPhase.INCOMING) hint(p, center, keysY, VoxClientHost.answerKeyName, "vox.call.answer", VoxTheme.OK)
        val endLabel = if (call.phase == CallPhase.INCOMING) "vox.call.decline" else "vox.call.hang_up"
        hint(p, center, keysY + 10, VoxClientHost.hangUpKeyName, endLabel, VoxTheme.DANGER)
    }

    private fun hint(p: Painter, center: Int, y: Int, key: String, label: String, color: Int) =
        p.textCentered(p.clipText("[$key] ${I18n.get(label)}", W - 8), center, y, color)

    private fun statusText(phase: CallPhase): String = when (phase) {
        CallPhase.INCOMING -> I18n.get("vox.call.incoming")
        CallPhase.OUTGOING -> I18n.get("vox.call.calling")
        else -> (VoxTheme.now() - phaseSince).toInt().let { "%d:%02d".format(it / 60, it % 60) }
    }
}
