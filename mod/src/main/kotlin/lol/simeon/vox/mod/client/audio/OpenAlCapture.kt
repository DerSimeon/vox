package lol.simeon.vox.mod.client.audio

import lol.simeon.vox.client.AudioCapture
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.mod.VoxMod
import org.lwjgl.openal.AL10
import org.lwjgl.openal.ALC10
import org.lwjgl.openal.ALC11
import org.lwjgl.system.MemoryUtil
import java.nio.ShortBuffer

/** Microphone via OpenAL capture (ALC_EXT_CAPTURE, part of LWJGL's openal which Minecraft ships). */
class OpenAlCapture(deviceName: String?) : AudioCapture {
    override val sampleRate: Int = Protocol.SAMPLE_RATE

    private val device: Long = ALC11.alcCaptureOpenDevice(
        deviceName?.takeIf { it.isNotEmpty() },
        sampleRate,
        AL10.AL_FORMAT_MONO16,
        sampleRate, // one second ring buffer
    ).also { if (it == 0L) throw java.io.IOException("Could not open microphone '${deviceName ?: "default"}'") }

    private val scratch: ShortBuffer = MemoryUtil.memAllocShort(Protocol.FRAME_SAMPLES * 8)
    private var started = false

    override fun start() {
        if (!started) {
            ALC11.alcCaptureStart(device)
            started = true
        }
    }

    override fun stop() {
        if (started) {
            ALC11.alcCaptureStop(device)
            started = false
        }
    }

    override fun read(buffer: ShortArray): Int {
        if (!started) return 0
        val available = ALC10.alcGetInteger(device, ALC11.ALC_CAPTURE_SAMPLES)
        val n = minOf(available, buffer.size, scratch.capacity())
        if (n <= 0) return 0
        scratch.clear()
        ALC11.alcCaptureSamples(device, scratch, n)
        scratch.limit(n)
        scratch.get(buffer, 0, n)
        return n
    }

    override fun close() {
        stop()
        ALC11.alcCaptureCloseDevice(device)
        MemoryUtil.memFree(scratch)
    }

    companion object {
        fun devices(): List<String> = deviceList(ALC11.ALC_CAPTURE_DEVICE_SPECIFIER)

        fun defaultDevice(): String? = ALC10.alcGetString(0, ALC11.ALC_CAPTURE_DEFAULT_DEVICE_SPECIFIER)

        internal fun deviceList(token: Int): List<String> {
            val raw = try {
                ALC10.alcGetString(0, token)
            } catch (e: RuntimeException) {
                VoxMod.logger.warn("Could not enumerate audio devices: ${e.message}")
                return emptyList()
            } ?: return emptyList()
            // LWJGL returns the first entry only for a NUL separated list; use the ALC utility instead.
            return org.lwjgl.openal.ALUtil.getStringList(0, token) ?: listOf(raw)
        }
    }
}
