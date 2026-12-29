package lol.simeon.vox.mod.client

import com.mojang.blaze3d.platform.InputConstants
import dev.architectury.event.events.client.ClientGuiEvent
import dev.architectury.event.events.client.ClientLifecycleEvent
import dev.architectury.event.events.client.ClientPlayerEvent
import dev.architectury.event.events.client.ClientTickEvent
import dev.architectury.platform.Platform
import dev.architectury.registry.client.keymappings.KeyMappingRegistry
import lol.simeon.vox.client.ClientEvent
import lol.simeon.vox.client.ConnectionState
import lol.simeon.vox.client.TalkTarget
import lol.simeon.vox.client.UdpClientTransport
import lol.simeon.vox.client.VoiceClient
import lol.simeon.vox.core.audio.OpusCodecs
import lol.simeon.vox.core.protocol.CallPhase
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.mod.VoxMod
import lol.simeon.vox.mod.api.VoxClientApi
import lol.simeon.vox.mod.client.audio.OpenAlCapture
import lol.simeon.vox.mod.client.audio.OpenAlOutput
import lol.simeon.vox.mod.client.call.CallCamera
import lol.simeon.vox.mod.client.call.CallWindow
import lol.simeon.vox.mod.config.ConfigFiles
import lol.simeon.vox.mod.config.VoxClientConfig
import net.minecraft.client.Camera
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import org.joml.Vector3f
import java.net.InetSocketAddress

/** Client-side wiring: audio devices, key bindings, HUD and the control channel. */
object VoxClientHost {
    @Volatile
    var config: VoxClientConfig = VoxClientConfig()
        private set

    lateinit var client: VoiceClient
        private set

    private lateinit var output: OpenAlOutput
    private val category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(VoxMod.MOD_ID, "main"))
    private val pushToTalk = key("push_to_talk", InputConstants.KEY_V)
    private val whisper = key("whisper", InputConstants.KEY_B)
    private val mute = key("mute", InputConstants.KEY_M)
    private val groupTalk = key("group_talk", InputConstants.KEY_G)
    private val deafen = key("deafen", InputConstants.KEY_N)
    private val voiceMenu = key("voice_menu", InputConstants.KEY_K)
    private val answerCall = key("answer_call", InputConstants.KEY_Y)
    private val hangUp = key("hang_up", InputConstants.KEY_H)

    val answerKeyName: String get() = answerCall.translatedKeyMessage.string
    val hangUpKeyName: String get() = hangUp.translatedKeyMessage.string

    private var lastAnnounceAt = 0L
    private var announceAttempts = 0

    //? if >=26.3 {
    /*private fun key(name: String, code: Int) = KeyMapping("key.vox.$name", InputConstants.Type.KEYBOARD, code, category)
    *///?} else {
    private fun key(name: String, code: Int) = KeyMapping("key.vox.$name", InputConstants.Type.KEYSYM, code, category)
    //?}

    fun register() {
        config = ConfigFiles.loadClient(Platform.getConfigFolder())
        output = OpenAlOutput(config.outputDevice)
        client = VoiceClient(
            config = config.toEngine(VoxMod.VERSION),
            codec = OpusCodecs.best(),
            output = output,
            control = { m -> ClientControlChannel.sendToServer(m) },
            transportFactory = UdpClientTransport,
        )
        client.addListener(::onClientEvent)
        val volumes = config.localVolumes.mapNotNull { (k, v) -> k.toIntOrNull()?.let { lol.simeon.vox.api.ParticipantId(it) to v } }
        client.roster.localVolumes.putAll(volumes)
        openMicrophone()
        client.start()

        for (k in listOf(pushToTalk, whisper, mute, groupTalk, deafen, voiceMenu, answerCall, hangUp)) KeyMappingRegistry.register(k)

        ClientControlChannel.register { client.handleControl(it) }
        ClientPlayerEvent.CLIENT_PLAYER_JOIN.register { announceAttempts = 0; lastAnnounceAt = 0 }
        ClientPlayerEvent.CLIENT_PLAYER_QUIT.register { client.disconnect("left server"); CallWindow.reset() }
        // Open OpenAL devices crash the process on exit with the OpenAL version of 1.21.11.
        ClientLifecycleEvent.CLIENT_STOPPING.register { client.close() }
        ClientTickEvent.CLIENT_POST.register { onTick(it) }
        ClientGuiEvent.RENDER_HUD.register { graphics, _ -> VoxHud.render(graphics) }
        VoxClientCommands.registerEvent()
        VoxMod.logger.info("Vox client ready (codec: ${OpusCodecs.best().name})")
    }

    fun openMicrophone() {
        try {
            client.setCapture(OpenAlCapture(config.microphoneDevice))
        } catch (e: java.io.IOException) {
            VoxMod.logger.error(e.message)
            client.setCapture(null)
        }
    }

    fun openVoiceMenu(mc: Minecraft) {
        //? if >=26.1 {
        mc.gui.setScreen(VoxVoiceScreen(mc.gui.screen()))
        //?} else {
        /*mc.setScreen(VoxVoiceScreen(mc.screen))
        *///?}
    }

    /** Re-create the OpenAL output on the configured device. */
    fun reopenOutput() {
        val next = OpenAlOutput(config.outputDevice)
        output = next
        client.replaceOutput(next)
    }

    fun saveConfig(updated: VoxClientConfig) {
        config = updated
        client.config = updated.toEngine(VoxMod.VERSION)
        ConfigFiles.saveClient(Platform.getConfigFolder(), updated)
    }

    /** Shows the call peer what the local player looks like right now. */
    fun sendAvatar(mc: Minecraft) {
        val player = mc.player ?: return
        ClientControlChannel.sendToServer(CallCamera.capture(player, camera(mc)))
    }

    private fun camera(mc: Minecraft): Camera {
        //? if >=26.1 {
        return mc.gameRenderer.mainCamera()
        //?} else {
        /*return mc.gameRenderer.getMainCamera()
        *///?}
    }

    private fun onTick(mc: Minecraft) {
        if (mc.player == null) return
        client.pushToTalkPressed = pushToTalk.isDown
        client.forceTransmit = VoxClientApi.anyTriggerActive()
        client.whisperPressed = whisper.isDown
        while (mute.consumeClick()) client.microphoneMuted = !client.microphoneMuted
        while (deafen.consumeClick()) client.deafened = !client.deafened
        while (voiceMenu.consumeClick()) openVoiceMenu(mc)
        while (groupTalk.consumeClick()) {
            client.talkTarget = if (client.talkTarget == TalkTarget.GROUP_ONLY) TalkTarget.PROXIMITY else TalkTarget.GROUP_ONLY
        }

        val phase = client.call.phase
        while (answerCall.consumeClick()) if (phase == CallPhase.INCOMING) ClientControlChannel.sendToServer(ControlMessage.CallAccept)
        while (hangUp.consumeClick()) if (phase != CallPhase.IDLE) ClientControlChannel.sendToServer(ControlMessage.CallEnd)
        CallWindow.tick(mc)

        // Listener follows the camera so panning matches what the player sees.
        val camera = camera(mc)
        val pos = camera.position()
        val rot = camera.rotation()
        val forward = Vector3f(0f, 0f, 1f).rotate(rot)
        val up = Vector3f(0f, 1f, 0f).rotate(rot)
        output.setListener(
            pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(),
            floatArrayOf(forward.x, forward.y, forward.z), floatArrayOf(up.x, up.y, up.z),
        )

        // Ask the server for a voice session until it answers (join ordering between sides is not guaranteed).
        if (client.state == ConnectionState.DISCONNECTED && announceAttempts < MAX_ANNOUNCES) {
            val now = System.currentTimeMillis()
            if (now - lastAnnounceAt > ANNOUNCE_INTERVAL_MS) {
                lastAnnounceAt = now
                announceAttempts++
                client.announce(serverHost(mc))
            }
        }
    }

    private fun serverHost(mc: Minecraft): String {
        if (mc.hasSingleplayerServer()) return "127.0.0.1"
        val remote = mc.connection?.connection?.remoteAddress as? InetSocketAddress
        return remote?.hostString ?: mc.currentServer?.ip?.substringBefore(':') ?: "127.0.0.1"
    }

    private fun onClientEvent(event: ClientEvent) {
        when (event) {
            is ClientEvent.Notice -> Minecraft.getInstance().execute {
                val text = Component.literal("[Vox] ${event.text}")
                //? if >=26.1 {
                Minecraft.getInstance().player?.sendSystemMessage(text)
                //?} else {
                /*Minecraft.getInstance().player?.displayClientMessage(text, false)
                *///?}
            }
            is ClientEvent.StateChanged -> VoxMod.logger.info("Voice connection: ${event.state}")
            is ClientEvent.Disconnected -> VoxMod.logger.info("Voice disconnected: ${event.reason}")
            else -> Unit
        }
    }

    private const val MAX_ANNOUNCES = 5
    private const val ANNOUNCE_INTERVAL_MS = 3_000L
}
