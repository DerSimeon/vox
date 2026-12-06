package lol.simeon.vox.mod.client.audio

import lol.simeon.vox.api.ParticipantId
import lol.simeon.vox.client.AudioOutput
import lol.simeon.vox.client.SpatialParams
import lol.simeon.vox.core.protocol.Protocol
import lol.simeon.vox.mod.VoxMod
import org.lwjgl.openal.AL
import org.lwjgl.openal.AL10
import org.lwjgl.openal.ALC
import org.lwjgl.openal.ALC10
import org.lwjgl.openal.ALC11
import org.lwjgl.openal.EXTThreadLocalContext
import org.lwjgl.system.MemoryUtil
import java.nio.ShortBuffer

/**
 * Playback through a private OpenAL device/context, made current only on the client audio thread via
 * ALC_EXT_thread_local_context so Minecraft's own sound engine is untouched. One streaming source per speaker.
 * Distance attenuation is disabled (the server already computed the gain); OpenAL only does the panning/HRTF.
 */
class OpenAlOutput(private val deviceName: String?) : AudioOutput {
    private class Source(val id: Int) {
        val queued = ArrayDeque<Int>()
        var started = false
    }

    private var device = 0L
    private var context = 0L
    private var initialised = false
    private val sources = HashMap<ParticipantId, Source>()
    private val freeBuffers = ArrayDeque<Int>()
    private val scratch: ShortBuffer = MemoryUtil.memAllocShort(Protocol.FRAME_SAMPLES)

    // Listener pose written from the render thread, applied on the audio thread.
    @Volatile private var lx = 0f
    @Volatile private var ly = 0f
    @Volatile private var lz = 0f
    @Volatile private var orientation = floatArrayOf(0f, 0f, 1f, 0f, 1f, 0f)

    fun setListener(x: Float, y: Float, z: Float, forward: FloatArray, up: FloatArray) {
        lx = x; ly = y; lz = z
        orientation = floatArrayOf(forward[0], forward[1], forward[2], up[0], up[1], up[2])
    }

    private fun ensureInitialised(): Boolean {
        if (initialised) return true
        try {
            device = ALC10.alcOpenDevice(deviceName?.takeIf { it.isNotEmpty() })
            check(device != 0L) { "alcOpenDevice failed for '${deviceName ?: "default"}'" }
            val alcCaps = ALC.createCapabilities(device)
            context = ALC10.alcCreateContext(device, null as IntArray?)
            check(context != 0L) { "alcCreateContext failed" }
            check(EXTThreadLocalContext.alcSetThreadContext(context)) { "alcSetThreadContext failed" }
            AL.setCurrentThread(AL.createCapabilities(alcCaps))
            AL10.alDistanceModel(AL10.AL_NONE)
            initialised = true
            VoxMod.logger.info("Vox audio output on '${ALC10.alcGetString(device, ALC11.ALC_ALL_DEVICES_SPECIFIER)}'")
        } catch (e: RuntimeException) {
            VoxMod.logger.error("Could not initialise OpenAL output: ${e.message}")
            releaseNative()
        }
        return initialised
    }

    override fun tick() {
        if (!ensureInitialised()) return
        AL10.alListener3f(AL10.AL_POSITION, lx, ly, lz)
        AL10.alListenerfv(AL10.AL_ORIENTATION, orientation)
        for (s in sources.values) reclaim(s)
    }

    override fun play(speaker: ParticipantId, pcm: ShortArray, params: SpatialParams) {
        if (!ensureInitialised()) return
        val source = sources.getOrPut(speaker) { Source(AL10.alGenSources()) }
        reclaim(source)
        if (source.queued.size >= MAX_QUEUED) {
            // Playback is behind (device stall); drop the oldest so latency does not grow unbounded.
            AL10.alSourceStop(source.id)
            reclaim(source)
            source.started = false
        }
        val buffer = freeBuffers.removeLastOrNull() ?: AL10.alGenBuffers()
        scratch.clear()
        scratch.put(pcm, 0, Protocol.FRAME_SAMPLES)
        scratch.flip()
        AL10.alBufferData(buffer, AL10.AL_FORMAT_MONO16, scratch, Protocol.SAMPLE_RATE)
        AL10.alSourceQueueBuffers(source.id, buffer)
        source.queued.addLast(buffer)

        AL10.alSourcef(source.id, AL10.AL_GAIN, params.gain.coerceIn(0f, 4f))
        if (params.positional) {
            AL10.alSourcei(source.id, AL10.AL_SOURCE_RELATIVE, AL10.AL_FALSE)
            AL10.alSource3f(source.id, AL10.AL_POSITION, params.x, params.y, params.z)
        } else {
            AL10.alSourcei(source.id, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE)
            AL10.alSource3f(source.id, AL10.AL_POSITION, 0f, 0f, 0f)
        }
        val state = AL10.alGetSourcei(source.id, AL10.AL_SOURCE_STATE)
        if (state != AL10.AL_PLAYING && (source.queued.size >= START_QUEUED || source.started)) {
            AL10.alSourcePlay(source.id)
            source.started = true
        }
    }

    override fun stop(speaker: ParticipantId) {
        if (!initialised) return
        val source = sources.remove(speaker) ?: return
        AL10.alSourceStop(source.id)
        reclaim(source)
        AL10.alDeleteSources(source.id)
    }

    /** Return processed buffers to the pool. */
    private fun reclaim(source: Source) {
        val processed = AL10.alGetSourcei(source.id, AL10.AL_BUFFERS_PROCESSED)
        repeat(processed) {
            val b = AL10.alSourceUnqueueBuffers(source.id)
            source.queued.remove(b)
            freeBuffers.addLast(b)
        }
        if (AL10.alGetSourcei(source.id, AL10.AL_SOURCE_STATE) == AL10.AL_STOPPED && source.queued.isEmpty()) {
            source.started = false
        }
    }

    override fun close() {
        if (initialised) {
            for (s in sources.values) {
                AL10.alSourceStop(s.id)
                reclaim(s)
                AL10.alDeleteSources(s.id)
            }
            sources.clear()
            for (b in freeBuffers) AL10.alDeleteBuffers(b)
            freeBuffers.clear()
        }
        releaseNative()
        MemoryUtil.memFree(scratch)
    }

    private fun releaseNative() {
        if (context != 0L) {
            EXTThreadLocalContext.alcSetThreadContext(0L)
            ALC10.alcDestroyContext(context)
            context = 0L
        }
        if (device != 0L) {
            ALC10.alcCloseDevice(device)
            device = 0L
        }
        initialised = false
    }

    companion object {
        private const val START_QUEUED = 3
        private const val MAX_QUEUED = 12

        fun devices(): List<String> = OpenAlCapture.deviceList(ALC11.ALC_ALL_DEVICES_SPECIFIER)
    }
}
