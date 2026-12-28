package lol.simeon.vox.mod.client.call

import lol.simeon.vox.core.protocol.ControlMessage
import lol.simeon.vox.mod.client.ui.VoxTheme
import net.minecraft.client.Camera
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.util.Mth
import net.minecraft.world.attribute.EnvironmentAttributes
import net.minecraft.world.entity.EquipmentSlot

//? if >=26.3 {
/*import net.minecraft.util.ARGB
import org.joml.Vector3fc
*///?}

/** Describes the local player for the person they are calling. */
object CallCamera {
    /** Wire order of [ControlMessage.CallAvatar.equipment]. */
    val SLOTS = listOf(
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
        EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
    )

    fun capture(player: LocalPlayer, camera: Camera): ControlMessage.CallAvatar {
        val probe = camera.attributeProbe()
        // Caves are darker than the sky above them.
        val light = player.level().getMaxLocalRawBrightness(player.blockPosition()) / 15.0
        fun lit(rgb: Int) = VoxTheme.brighten(rgb, 0.2 + 0.8 * light) and 0xFFFFFF
        val fog = rgb(probe.getValue(EnvironmentAttributes.FOG_COLOR, 1f))
        // Dimensions without a sky (Nether) report black.
        val sky = rgb(probe.getValue(EnvironmentAttributes.SKY_COLOR, 1f)).takeIf { it != 0 } ?: fog
        return ControlMessage.CallAvatar(
            headYaw = Mth.wrapDegrees(player.yHeadRot - player.yBodyRot),
            pitch = player.xRot,
            walkSpeed = player.walkAnimation.speed(),
            crouching = player.isCrouching,
            skyColor = lit(sky),
            fogColor = lit(fog),
            equipment = SLOTS.map { slot ->
                val stack = player.getItemBySlot(slot)
                if (stack.isEmpty) "" else BuiltInRegistries.ITEM.getKey(stack.item).toString()
            },
        )
    }

    //? if >=26.3 {
    /*private fun rgb(color: Vector3fc): Int = ARGB.colorFromFloat(0f, color.x(), color.y(), color.z())
    *///?} else {
    private fun rgb(color: Int): Int = color and 0xFFFFFF
    //?}
}
