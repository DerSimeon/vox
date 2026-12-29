package lol.simeon.vox.mod.client.call

import com.mojang.authlib.GameProfile
import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.mod.client.ui.Painter
import lol.simeon.vox.mod.client.ui.VoxTheme
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.RemotePlayer
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.Pose
import net.minecraft.world.item.ItemStack
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.UUID
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Live picture of a call peer. The peer may be in another world, so this draws a stand-in player that is never
 * added to the level: skin from the tab list, everything else from the latest [ControlMessage.CallAvatar].
 */
class CallPortrait(private val level: ClientLevel, private val uuid: UUID, name: String) {
    /** Rendering needs an entity id; the server only hands out positive ones, so this never matches a real entity. */
    private val standIn = RemotePlayer(level, GameProfile(uuid, name)).apply { setId(-1) }
    private var equipment: List<String> = emptyList()
    private var headYaw = 0f
    private var pitch = 0f
    private var nod = 0f
    private var walkSpeed = 0f
    private var walkPos = 0f
    private var lastFrame = VoxTheme.now()

    fun shows(level: ClientLevel, uuid: UUID) = this.level === level && this.uuid == uuid

    /** [voice] is the peer's loudness, 0..1. */
    fun draw(p: Painter, x: Int, y: Int, w: Int, h: Int, avatar: ControlMessage.CallAvatar?, voice: Float) {
        val sky = avatar?.let { VoxTheme.withAlpha(it.skyColor, 1.0) } ?: VoxTheme.SURFACE
        val fog = avatar?.let { VoxTheme.withAlpha(it.fogColor, 1.0) } ?: VoxTheme.PANEL_LIGHT
        p.gradient(x, y, w, h, sky, fog)
        animate(avatar, voice)
        avatar?.let { wear(it.equipment) }
        standIn.pose = if (avatar?.crouching == true) Pose.CROUCHING else Pose.STANDING

        val state = renderState()
        val upright = Quaternionf().rotateZ(PI.toFloat())
        val center = Vector3f(0f, FOCUS_HEIGHT, 0f)
        //? if >=26.1 {
        p.g.entity(state, h * ZOOM, center, upright, null, x, y, x + w, y + h)
        //?} else {
        /*p.g.submitEntityRenderState(state, h * ZOOM, center, upright, null, x, y, x + w, y + h)
        *///?}
    }

    private fun renderState(): AvatarRenderState {
        val renderer = Minecraft.getInstance().entityRenderDispatcher.getRenderer(standIn)
        val state = renderer.createRenderState(standIn, 1f) as AvatarRenderState
        state.lightCoords = FULL_BRIGHT // otherwise lit by whatever is at the stand-in's position
        state.shadowPieces.clear()
        state.outlineColor = 0
        state.nameTag = null
        state.scoreText = null
        state.ageInTicks = (VoxTheme.now() * TICKS % AGE_WRAP).toFloat()
        state.bodyRot = 180f // facing the viewer
        state.yRot = headYaw
        state.xRot = pitch - nod
        state.walkAnimationPos = walkPos
        state.walkAnimationSpeed = walkSpeed
        // A stand-in has no client options, which would hide every outer skin layer.
        state.showHat = true
        state.showJacket = true
        state.showLeftSleeve = true
        state.showRightSleeve = true
        state.showLeftPants = true
        state.showRightPants = true
        state.showCape = true
        return state
    }

    /** Updates arrive ~10 times per second; glide towards them. */
    private fun animate(avatar: ControlMessage.CallAvatar?, voice: Float) {
        val now = VoxTheme.now()
        val dt = (now - lastFrame).coerceIn(0.0, 0.25)
        lastFrame = now
        val k = (1 - exp(-dt * GLIDE)).toFloat()
        headYaw += ((avatar?.headYaw ?: 0f).coerceIn(-90f, 90f) - headYaw) * k
        pitch += ((avatar?.pitch ?: 0f).coerceIn(-90f, 90f) - pitch) * k
        // Normal speech peaks far below full scale; the square root keeps it visible.
        nod += (sqrt(voice.coerceIn(0f, 1f)) * TALK_NOD - nod) * k
        walkSpeed += ((avatar?.walkSpeed ?: 0f).coerceIn(0f, 1f) - walkSpeed) * k
        walkPos += walkSpeed * (dt * TICKS).toFloat()
    }

    private fun wear(items: List<String>) {
        if (items == equipment) return
        equipment = items
        CallCamera.SLOTS.forEachIndexed { i, slot -> standIn.setItemSlot(slot, stack(items.getOrNull(i))) }
    }

    /** Ids come from another client: anything this game does not know is simply not drawn. */
    private fun stack(id: String?): ItemStack {
        val key = id?.takeIf { it.isNotEmpty() }?.let { Identifier.tryParse(it) } ?: return ItemStack.EMPTY
        return BuiltInRegistries.ITEM.getOptional(key).map { ItemStack(it) }.orElse(ItemStack.EMPTY)
    }

    private companion object {
        const val TICKS = 20.0
        const val AGE_WRAP = 72_000.0
        const val GLIDE = 14.0

        /** Degrees the head tips back at full loudness. */
        const val TALK_NOD = 26f

        /** Packed sky and block light 15; the constant's class differs between Minecraft versions. */
        const val FULL_BRIGHT = 0xF000F0

        /** Model height (blocks) in the middle of the picture, and pixels per block relative to its height. */
        const val FOCUS_HEIGHT = 1.2f
        const val ZOOM = 0.56f
    }
}
