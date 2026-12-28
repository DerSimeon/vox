package lol.simeon.vox.mod.client

import lol.simeon.vox.client.ConnectionState
import lol.simeon.vox.client.TalkMode
import lol.simeon.vox.api.VoiceCategory
import lol.simeon.vox.core.protocol.CategoryInfo
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.mod.client.audio.OpenAlCapture
import lol.simeon.vox.mod.client.audio.OpenAlOutput
import lol.simeon.vox.mod.client.ui.Painter
import lol.simeon.vox.mod.client.ui.PixelIcons
import lol.simeon.vox.mod.client.ui.VoxBrand
import lol.simeon.vox.mod.client.ui.VoxButton
import lol.simeon.vox.mod.client.ui.VoxDropdown
import lol.simeon.vox.mod.client.ui.VoxMeter
import lol.simeon.vox.mod.client.ui.VoxSlider
import lol.simeon.vox.mod.client.ui.VoxTabs
import lol.simeon.vox.mod.client.ui.VoxTheme
import lol.simeon.vox.mod.client.ui.VoxToggle
import lol.simeon.vox.mod.config.VoxClientConfig
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.language.I18n
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor as Graphics
//?} else {
/*import net.minecraft.client.gui.GuiGraphics as Graphics
*///?}

/**
 * Voice menu: a settings panel in the style of modern game / Discord voice settings. Header with the
 * wordmark, a tab bar (Audio / Groups / Display), and rows of "label + hint on the left, control on the right".
 * All drawing goes through [Painter]; vanilla widgets are only used for text input.
 */
class VoxVoiceScreen(private val parent: Screen?) : Screen(Component.translatable("vox.screen.title")) {
    private enum class Tab { AUDIO, VOLUME, GROUPS, DISPLAY }

    private class Row(val y: Int, val label: String, val hint: String?)

    private val client get() = VoxClientHost.client
    private var cfg = VoxClientHost.config
    private var tab = Tab.AUDIO

    private var px = 0
    private var py = 0
    private var pw = 0
    private var ph = 0
    private var contentTop = 0

    private val rows = ArrayList<Row>()
    private var groupListTop = 0
    private val dropdowns = ArrayList<VoxDropdown<*>>()
    private var meter: VoxMeter? = null

    private var groupName: EditBox? = null
    private var groupPassword: EditBox? = null
    private var isolated = false
    private val groupCards = ArrayList<GroupCard>()
    private var lastRoster = -1

    private class GroupCard(val y: Int, val name: String, val members: Int, val locked: Boolean, val mine: Boolean, val button: VoxButton)

    // ---- layout ---------------------------------------------------------------------------------------------

    override fun init() {
        cfg = VoxClientHost.config
        pw = PANEL_W.coerceAtMost(width - 8)
        ph = PANEL_H.coerceAtMost(height - 8)
        px = (width - pw) / 2
        py = (height - ph) / 2
        contentTop = py + HEADER_H + TABS_H + 10
        rows.clear()
        dropdowns.clear()
        groupCards.clear()
        meter = null
        groupName = null
        groupPassword = null

        val tabNames = Tab.entries.map { I18n.get("vox.screen.tab.${it.name.lowercase()}") }
        addRenderableWidget(
            VoxTabs(px + PAD, py + HEADER_H, pw - PAD * 2, TABS_H, tabNames, tab.ordinal) {
                tab = Tab.entries[it]
                rebuildWidgets()
            },
        )
        when (tab) {
            Tab.AUDIO -> audioTab()
            Tab.VOLUME -> volumeTab()
            Tab.GROUPS -> groupsTab()
            Tab.DISPLAY -> displayTab()
        }
        val done = Component.translatable("vox.screen.done")
        addRenderableWidget(VoxButton(px + pw - PAD - 80, py + ph - PAD - 20, 80, 20, done, primary = true) { onClose() })
        lastRoster = -1
        refreshGroups()
    }

    private val controlX: Int get() = px + pw - PAD - CONTROL_W

    private fun row(y: Int, key: String, hint: Boolean = true): Int {
        rows += Row(y, I18n.get(key), if (hint) I18n.get("$key.hint") else null)
        return y
    }

    private fun audioTab() {
        var y = contentTop
        val inputs = listOf("") + OpenAlCapture.devices()
        dropdown(row(y, "vox.screen.input", hint = false), inputs, inputs.firstOrNull { it == cfg.microphoneDevice } ?: "", ::deviceLabel) {
            save(cfg.copy(microphoneDevice = it))
            VoxClientHost.openMicrophone()
        }
        y += ROW_H
        val outputs = listOf("") + OpenAlOutput.devices()
        dropdown(row(y, "vox.screen.output", hint = false), outputs, outputs.firstOrNull { it == cfg.outputDevice } ?: "", ::deviceLabel) {
            save(cfg.copy(outputDevice = it))
            VoxClientHost.reopenOutput()
        }
        y += ROW_H
        row(y, "vox.screen.input_level")
        meter = addRenderableWidget(VoxMeter(controlX, y + 7, CONTROL_W, 12))
        y += ROW_H
        slider(row(y, "vox.screen.mic_gain"), cfg.microphoneGain / MAX_GAIN, ::percentLabel) {
            save(cfg.copy(microphoneGain = (it * MAX_GAIN).toFloat()))
        }
        y += ROW_H
        slider(row(y, "vox.screen.volume"), cfg.outputGain / MAX_GAIN, ::percentLabel) {
            save(cfg.copy(outputGain = (it * MAX_GAIN).toFloat()))
        }
        y += ROW_H
        dropdown(row(y, "vox.screen.talk_mode"), TalkMode.entries, cfg.talkMode, ::talkModeLabel) { save(cfg.copy(talkMode = it)) }
        y += ROW_H
        slider(row(y, "vox.screen.vad_threshold"), (cfg.vadOpenDb - VoxMeter.MIN_DB) / -VoxMeter.MIN_DB, ::dbLabel) {
            val db = (it * -VoxMeter.MIN_DB + VoxMeter.MIN_DB).toFloat()
            save(cfg.copy(vadOpenDb = db, vadCloseDb = db - 5f))
        }
    }

    /** One slider per voice category the server announced (its own ones included, e.g. a radio). */
    private fun volumeTab() {
        shownCategories = client.roster.categories
        var y = contentTop
        // ponytail: no scrolling; the panel fits MAX_CATEGORY_ROWS, add a scroll list if servers need more
        for (c in visibleCategories().take(MAX_CATEGORY_ROWS)) {
            val key = "vox.category.${c.name}"
            val label = I18n.get(key).takeIf { it != key } ?: c.displayName // I18n.get returns the key when missing
            rows += Row(y, label, null)
            slider(y, (cfg.categoryVolumes[c.name] ?: 1f) / MAX_GAIN, ::percentLabel) {
                save(cfg.copy(categoryVolumes = cfg.categoryVolumes + (c.name to (it * MAX_GAIN).toFloat())))
            }
            y += ROW_H
        }
        if (rows.isEmpty()) rows += Row(y, I18n.get("vox.screen.not_connected"), null)
    }

    private var shownCategories: Map<Int, CategoryInfo> = emptyMap()

    /** Hides categories this player cannot hear on this server. */
    private fun visibleCategories(): List<CategoryInfo> {
        val roster = client.roster
        val groups = client.settings?.groupsEnabled == true
        return roster.categories.values.sortedBy { it.id }.filter {
            when (it.id) {
                VoiceCategory.GROUP.id -> groups
                VoiceCategory.CHANNEL.id -> roster.channels.isNotEmpty()
                VoiceCategory.SPECTATE.id -> roster.self.isAdmin
                else -> true
            }
        }
    }

    private fun groupsTab() {
        var y = contentTop
        // current group summary row
        y += ROW_H
        // new group form: name | password | isolated | create
        val fieldW = (pw - PAD * 2 - 8 - 90 - 8) / 2
        groupName = field(px + PAD, y, fieldW, "vox.screen.group_name", 32)
        groupPassword = field(px + PAD + fieldW + 8, y, fieldW, "vox.screen.group_password", 32)
        addRenderableWidget(
            VoxButton(px + pw - PAD - 90, y, 90, 18, Component.translatable("vox.screen.create"), primary = true) {
                val name = groupName?.value?.trim().orEmpty()
                if (name.isNotEmpty()) send(ControlMessage.GroupCreate(name, groupPassword?.value?.takeIf { it.isNotEmpty() }, isolated))
            },
        )
        y += 24
        addRenderableWidget(VoxToggle(px + PAD, y + 1, 24, 12, Component.translatable("vox.screen.isolated"), isolated) { isolated = it })
        y += 22
        groupListTop = y
    }

    private fun displayTab() {
        var y = contentTop
        toggle(row(y, "vox.screen.show_hud"), cfg.showHud) { save(cfg.copy(showHud = it)) }
        y += ROW_H
        toggle(row(y, "vox.screen.show_speakers"), cfg.showSpeakers) { save(cfg.copy(showSpeakers = it)) }
    }

    private fun <T> dropdown(y: Int, values: List<T>, current: T, display: (T) -> String, onChange: (T) -> Unit) {
        val d = VoxDropdown(controlX, y + 3, CONTROL_W, 20, values, current, display, onChange)
        dropdowns += addRenderableWidget(d)
    }

    private fun slider(y: Int, value: Float, format: (Double) -> String, onChange: (Double) -> Unit) {
        val w = CONTROL_W - VoxSlider.VALUE_W
        addRenderableWidget(VoxSlider(controlX, y + 4, w, 18, Component.empty(), value.toDouble(), format, onChange))
    }

    private fun toggle(y: Int, value: Boolean, onChange: (Boolean) -> Unit) {
        addRenderableWidget(VoxToggle(px + pw - PAD - 24, y + 7, 24, 12, Component.empty(), value, onChange))
    }

    private fun field(x: Int, y: Int, w: Int, hintKey: String, max: Int): EditBox {
        val box = EditBox(font, x + 4, y + 5, w - 8, 10, Component.translatable(hintKey))
        box.setHint(Component.translatable(hintKey))
        box.setMaxLength(max)
        box.setBordered(false)
        return addRenderableWidget(box)
    }

    // ---- painting -------------------------------------------------------------------------------------------

    private fun paintPanel(g: Graphics) {
        val p = Painter(g)
        p.fill(0, 0, width, height, 0xA6000000.toInt())
        p.roundRect(px + 2, py + 3, pw, ph, VoxTheme.SHADOW)
        p.roundRect(px, py, pw, ph, VoxTheme.BG)
        p.roundFrame(px, py, pw, ph, VoxTheme.BORDER)
        // header
        VoxBrand.draw(p, px + PAD, py + 10, 2)
        p.textRight(I18n.get("vox.screen.title"), px + pw - PAD, py + 14, VoxTheme.TEXT_DIM)
        // rows: label + hint left, hairline separators
        val labelX = px + PAD
        for ((i, r) in rows.withIndex()) {
            if (i > 0) p.fill(labelX, r.y - 3, pw - PAD * 2, 1, VoxTheme.withAlpha(VoxTheme.BORDER, 0.6))
            if (r.hint == null) {
                p.text(r.label, labelX, r.y + 8, VoxTheme.TEXT)
            } else {
                p.text(r.label, labelX, r.y + 3, VoxTheme.TEXT)
                p.text(p.clipText(r.hint, pw - PAD * 2 - CONTROL_W - 12), labelX, r.y + 14, VoxTheme.TEXT_DIM)
            }
        }
        when (tab) {
            Tab.AUDIO -> feedMeter()
            Tab.VOLUME -> Unit
            Tab.GROUPS -> paintGroups(p)
            Tab.DISPLAY -> paintDisplay(p)
        }
        // footer: connection state
        val footerY = py + ph - PAD - 20 + 6
        val connected = client.state == ConnectionState.CONNECTED
        p.fill(px + PAD, footerY + 2, 4, 4, if (connected) VoxTheme.OK else VoxTheme.WARN)
        val online = client.roster.participants.size + 1 // the server leaves you out of your own roster
        val state = if (connected) "$online online, ${client.rttMs} ms" else I18n.get("vox.screen.not_connected")
        p.text(state, px + PAD + 8, footerY, VoxTheme.TEXT_DIM)
    }

    private fun feedMeter() {
        val m = meter ?: return
        m.levelDb = client.microphoneLevelDb
        m.gateOpen = client.isTransmitting || (cfg.talkMode == TalkMode.VOICE_ACTIVATION && client.voiceDetected)
        m.thresholdDb = if (cfg.talkMode == TalkMode.VOICE_ACTIVATION) cfg.vadOpenDb else null
    }

    private fun paintGroups(p: Painter) {
        val roster = client.roster
        val mine = roster.myGroup()
        val y = contentTop
        p.text(I18n.get("vox.screen.your_group").uppercase(), px + PAD, y, VoxTheme.ACCENT)
        if (mine != null) {
            PixelIcons.GROUP.draw(p, px + PAD, y + 12, 1, VoxTheme.TEXT)
            p.text(mine.name, px + PAD + 13, y + 12, VoxTheme.TEXT)
            p.text(I18n.get("vox.screen.members", mine.members.size), px + PAD + 13 + p.width(mine.name) + 8, y + 12, VoxTheme.TEXT_DIM)
        } else {
            p.text(I18n.get("vox.screen.no_group"), px + PAD, y + 12, VoxTheme.TEXT_DIM)
        }
        // form frames
        val formY = contentTop + ROW_H
        val fieldW = (pw - PAD * 2 - 8 - 90 - 8) / 2
        fieldFrame(p, px + PAD, formY, fieldW, groupName?.isFocused == true)
        fieldFrame(p, px + PAD + fieldW + 8, formY, fieldW, groupPassword?.isFocused == true)
        p.text(I18n.get("vox.screen.isolated"), px + PAD + 30, formY + 24 + 3, VoxTheme.TEXT_DIM)
        // list
        p.text(I18n.get("vox.screen.available_groups").uppercase(), px + PAD, groupListTop, VoxTheme.ACCENT)
        if (groupCards.isEmpty()) p.text(I18n.get("vox.screen.no_groups"), px + PAD, groupListTop + 12, VoxTheme.TEXT_DIM)
        for (card in groupCards) {
            p.roundRect(px + PAD, card.y, pw - PAD * 2, CARD_H, if (card.mine) VoxTheme.SURFACE_HOVER else VoxTheme.SURFACE)
            p.roundFrame(px + PAD, card.y, pw - PAD * 2, CARD_H, if (card.mine) VoxTheme.ACCENT_DIM else VoxTheme.BORDER)
            PixelIcons.GROUP.draw(p, px + PAD + 6, card.y + 5, 1, if (card.mine) VoxTheme.ACCENT else VoxTheme.TEXT_DIM)
            p.text(card.name, px + PAD + 20, card.y + 5, VoxTheme.TEXT)
            var infoX = px + PAD + 20 + p.width(card.name) + 8
            if (card.locked) {
                p.text("*", infoX, card.y + 5, VoxTheme.WARN)
                infoX += 8
            }
            p.text(I18n.get("vox.screen.members", card.members), infoX, card.y + 5, VoxTheme.TEXT_DIM)
        }
    }

    private fun paintDisplay(p: Painter) {
        val y = contentTop + ROW_H * 2 + 6
        p.text(I18n.get("vox.screen.shortcuts").uppercase(), px + PAD, y, VoxTheme.ACCENT)
        val keys = listOf(
            "V" to I18n.get("key.vox.push_to_talk"),
            "B" to I18n.get("key.vox.whisper"),
            "M" to I18n.get("key.vox.mute"),
            "N" to I18n.get("key.vox.deafen"),
            "G" to I18n.get("key.vox.group_talk"),
            "K" to I18n.get("key.vox.voice_menu"),
            VoxClientHost.answerKeyName to I18n.get("key.vox.answer_call"),
            VoxClientHost.hangUpKeyName to I18n.get("key.vox.hang_up"),
        )
        keys.forEachIndexed { i, (key, desc) ->
            val ky = y + 14 + i * 13
            p.roundRect(px + PAD, ky - 2, 14, 12, VoxTheme.SURFACE)
            p.roundFrame(px + PAD, ky - 2, 14, 12, VoxTheme.BORDER_LIGHT)
            p.textCentered(key, px + PAD + 7, ky, VoxTheme.TEXT)
            p.text(desc, px + PAD + 20, ky, VoxTheme.TEXT_DIM)
        }
    }

    private fun fieldFrame(p: Painter, x: Int, y: Int, w: Int, focused: Boolean) {
        p.roundRect(x, y, w, 18, VoxTheme.SURFACE)
        p.roundFrame(x, y, w, 18, if (focused) VoxTheme.ACCENT else VoxTheme.BORDER)
    }

    private fun paintPopups(g: Graphics, mouseX: Int, mouseY: Int) {
        val p = Painter(g)
        for (d in dropdowns) d.paintPopup(p, mouseX, mouseY)
    }

    //? if >=26.1 {
    override fun extractBackground(g: Graphics, mouseX: Int, mouseY: Int, partialTick: Float) = paintPanel(g)

    override fun extractRenderState(g: Graphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(g, mouseX, mouseY, partialTick)
        g.nextStratum()
        paintPopups(g, mouseX, mouseY)
    }
    //?} else {
    /*override fun renderBackground(g: Graphics, mouseX: Int, mouseY: Int, partialTick: Float) = paintPanel(g)

    override fun render(g: Graphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.render(g, mouseX, mouseY, partialTick)
        paintPopups(g, mouseX, mouseY)
    }
    *///?}

    // ---- input ------------------------------------------------------------------------------------------------

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        for (d in dropdowns) {
            if (d.open) {
                val consumed = d.popupClick(event.x(), event.y())
                if (consumed) return true
            }
        }
        val handled = super.mouseClicked(event, doubleClick)
        // clicking one dropdown closes the others
        val opened = dropdowns.firstOrNull { it.open }
        for (d in dropdowns) if (d !== opened) d.close()
        return handled
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        for (d in dropdowns) if (d.popupScroll(mouseX, mouseY, scrollY)) return true
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    // ---- state ----------------------------------------------------------------------------------------------

    override fun tick() {
        super.tick()
        if (tab == Tab.VOLUME && client.roster.categories != shownCategories) rebuildWidgets()
        refreshGroups()
    }

    private fun refreshGroups() {
        if (tab != Tab.GROUPS) return
        val roster = client.roster
        val key = roster.groups.toList().hashCode() * 31 + (roster.self.group?.value ?: 0) + client.state.ordinal
        if (key == lastRoster) return
        lastRoster = key
        for (c in groupCards) removeWidget(c.button)
        groupCards.clear()
        val groups = roster.groups.sortedBy { it.group.value }.take(MAX_GROUP_ROWS)
        var y = groupListTop + 12
        for (g in groups) {
            val mine = roster.self.group == g.group
            val label = if (mine) I18n.get("vox.screen.leave") else I18n.get("vox.screen.join")
            val button = VoxButton(px + pw - PAD - 58, y + 2, 52, CARD_H - 4, Component.literal(label), primary = !mine) {
                val password = groupPassword?.value?.takeIf { it.isNotEmpty() }
                send(if (mine) ControlMessage.GroupLeave else ControlMessage.GroupJoin(g.group, password))
            }
            groupCards += GroupCard(y, g.name, g.members.size, g.hasPassword, mine, addRenderableWidget(button))
            y += CARD_H + 4
        }
    }

    private fun send(message: ControlMessage) {
        if (client.state == ConnectionState.CONNECTED) ClientControlChannel.sendToServer(message)
    }

    private fun save(updated: VoxClientConfig) {
        cfg = updated
        VoxClientHost.saveConfig(updated)
    }

    private fun deviceLabel(device: String): String =
        if (device.isEmpty()) I18n.get("vox.screen.default_device") else device.removePrefix("OpenAL Soft on ")

    private fun talkModeLabel(mode: TalkMode) =
        I18n.get(if (mode == TalkMode.PUSH_TO_TALK) "vox.screen.talk_mode.ptt" else "vox.screen.talk_mode.vad")

    private fun dbLabel(v: Double) = "${(v * -VoxMeter.MIN_DB + VoxMeter.MIN_DB).roundToInt()} dB"

    private fun percentLabel(v: Double) = "${(v * MAX_GAIN * 100).roundToInt()}%"

    override fun onClose() {
        val mc = minecraft ?: return
        //? if >=26.1 {
        mc.gui.setScreen(parent)
        //?} else {
        /*mc.setScreen(parent)
        *///?}
    }

    override fun isPauseScreen(): Boolean = false

    private companion object {
        const val PANEL_W = 440
        const val PANEL_H = 290
        const val PAD = 16
        const val HEADER_H = 40
        const val TABS_H = 18
        const val ROW_H = 30
        const val CONTROL_W = 176
        const val CARD_H = 20
        const val MAX_GROUP_ROWS = 5
        const val MAX_CATEGORY_ROWS = 6
        const val MAX_GAIN = 2f
    }
}
