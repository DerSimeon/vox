package lol.simeon.vox.mod.config

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import lol.simeon.vox.client.TalkMode
import lol.simeon.vox.mod.VoxMod
import java.nio.file.Files
import java.nio.file.Path

/** JSON persistence for the client config (server config lives in the engine: [lol.simeon.vox.server.config.ServerSettingsJson]). */
object ConfigFiles {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun loadClient(dir: Path): VoxClientConfig {
        val file = dir.resolve("vox-client.json")
        val json = read(file) ?: JsonObject()
        val d = VoxClientConfig()
        val cfg = VoxClientConfig(
            talkMode = runCatching { TalkMode.valueOf(json.str("talkMode", d.talkMode.name)) }.getOrDefault(d.talkMode),
            vadOpenDb = json.flt("vadOpenDb", d.vadOpenDb),
            vadCloseDb = json.flt("vadCloseDb", d.vadCloseDb),
            microphoneGain = json.flt("microphoneGain", d.microphoneGain),
            outputGain = json.flt("outputGain", d.outputGain),
            microphoneDevice = json.str("microphoneDevice", d.microphoneDevice),
            outputDevice = json.str("outputDevice", d.outputDevice),
            bitrate = json.int("bitrate", d.bitrate),
            showHud = json.bool("showHud", d.showHud),
            showWatermark = json.bool("showWatermark", d.showWatermark),
            showSpeakers = json.bool("showSpeakers", d.showSpeakers),
            hudX = json.int("hudX", d.hudX),
            hudY = json.int("hudY", d.hudY),
            localVolumes = json.obj("localVolumes").entrySet().associate { it.key to it.value.asFloat },
            categoryVolumes = json.obj("categoryVolumes").entrySet().associate { it.key to it.value.asFloat },
        )
        saveClient(dir, cfg)
        return cfg
    }

    fun saveClient(dir: Path, cfg: VoxClientConfig) {
        write(dir.resolve("vox-client.json"), gson.toJsonTree(cfg).asJsonObject)
    }

    private fun read(file: Path): JsonObject? {
        if (!Files.exists(file)) return null
        return try {
            JsonParser.parseString(Files.readString(file)).asJsonObject
        } catch (e: RuntimeException) {
            VoxMod.logger.error("Could not parse ${file.fileName}, using defaults: ${e.message}")
            null
        }
    }

    private fun write(file: Path, json: JsonObject) {
        try {
            Files.createDirectories(file.parent)
            Files.writeString(file, gson.toJson(json))
        } catch (e: java.io.IOException) {
            VoxMod.logger.error("Could not write ${file.fileName}: ${e.message}")
        }
    }

    private fun JsonObject.obj(k: String): JsonObject = get(k)?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
    private fun JsonObject.int(k: String, d: Int) = get(k)?.takeIf { it.isJsonPrimitive }?.asInt ?: d
    private fun JsonObject.flt(k: String, d: Float) = get(k)?.takeIf { it.isJsonPrimitive }?.asFloat ?: d
    private fun JsonObject.str(k: String, d: String) = get(k)?.takeIf { it.isJsonPrimitive }?.asString ?: d
    private fun JsonObject.bool(k: String, d: Boolean) = get(k)?.takeIf { it.isJsonPrimitive }?.asBoolean ?: d
}
