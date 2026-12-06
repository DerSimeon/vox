package lol.simeon.vox.server.config

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import lol.simeon.vox.server.web.WebBridgeConfig
import java.nio.file.Files
import java.nio.file.Path
import java.util.logging.Logger

/**
 * JSON persistence for [ServerSettings]. Fields are read explicitly with defaults so a file written by an
 * older version (or edited by hand) never leaves a Kotlin non-null property unset. Gson is provided by the
 * host (Minecraft and Paper both bundle it).
 */
class ServerSettingsJson(private val logger: Logger = Logger.getLogger("vox")) {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun load(dir: Path): ServerSettings {
        val file = dir.resolve("vox-server.json")
        val json = read(file) ?: JsonObject()
        val d = ServerSettings()
        val occ = json.obj("occlusion")
        val dOcc = d.occlusion
        val cfg = ServerSettings(
            port = json.int("port", d.port),
            bindAddress = json.str("bindAddress", d.bindAddress),
            advertisedHost = json.str("advertisedHost", d.advertisedHost),
            maxDistance = json.dbl("maxDistance", d.maxDistance),
            whisperDistance = json.dbl("whisperDistance", d.whisperDistance),
            gainCurve = json.str("gainCurve", d.gainCurve),
            groupsEnabled = json.bool("groupsEnabled", d.groupsEnabled),
            groupProximity = json.bool("groupProximity", d.groupProximity),
            occlusion = ServerSettings.Occlusion(
                enabled = occ.bool("enabled", dOcc.enabled),
                strength = occ.flt("strength", dOcc.strength),
                minGain = occ.flt("minGain", dOcc.minGain),
                cacheTtlMs = occ.int("cacheTtlMs", dOcc.cacheTtlMs.toInt()).toLong(),
                solidDefault = occ.flt("solidDefault", dOcc.solidDefault),
                materials = occ.obj("materials").takeIf { it.size() > 0 }?.entrySet()
                    ?.associate { it.key to it.value.asFloat } ?: dOcc.materials,
                chunkRefreshTicks = occ.int("chunkRefreshTicks", dOcc.chunkRefreshTicks),
                sampleHalfHeight = occ.int("sampleHalfHeight", dOcc.sampleHalfHeight),
            ),
            channels = json.getAsJsonArray("channels")?.map { it.asJsonObject }?.map {
                ServerSettings.Channel(
                    id = it.str("id", "channel"),
                    displayName = it.str("displayName", it.str("id", "channel")),
                    permission = it.get("permission")?.takeIf { p -> !p.isJsonNull }?.asString,
                    autoJoin = it.bool("autoJoin", false),
                )
            } ?: d.channels,
            showSpeakers = json.bool("showSpeakers", d.showSpeakers),
            adminPermissionLevel = json.int("adminPermissionLevel", d.adminPermissionLevel),
            keepaliveMs = json.int("keepaliveMs", d.keepaliveMs),
            timeoutMs = json.int("timeoutMs", d.timeoutMs),
            web = readWeb(json.obj("web"), d.web),
        )
        save(dir, cfg)
        return cfg
    }

    fun save(dir: Path, cfg: ServerSettings) {
        write(dir.resolve("vox-server.json"), gson.toJsonTree(cfg).asJsonObject)
    }

    private fun readWeb(w: JsonObject, d: WebBridgeConfig) = WebBridgeConfig(
        enabled = w.bool("enabled", d.enabled),
        bindAddress = w.str("bindAddress", d.bindAddress),
        port = w.int("port", d.port),
        publicHost = w.str("publicHost", d.publicHost),
        tlsCertChainPem = w.str("tlsCertChainPem", d.tlsCertChainPem),
        tlsPrivateKeyPem = w.str("tlsPrivateKeyPem", d.tlsPrivateKeyPem),
        stunServers = w.getAsJsonArray("stunServers")?.map { it.asString } ?: d.stunServers,
        udpPortMin = w.int("udpPortMin", d.udpPortMin),
        udpPortMax = w.int("udpPortMax", d.udpPortMax),
        devPage = w.bool("devPage", d.devPage),
        tokenTtlSeconds = w.int("tokenTtlSeconds", d.tokenTtlSeconds),
    )

    private fun read(file: Path): JsonObject? {
        if (!Files.exists(file)) return null
        return try {
            JsonParser.parseString(Files.readString(file)).asJsonObject
        } catch (e: RuntimeException) {
            logger.warning("Could not parse ${file.fileName}, using defaults: ${e.message}")
            null
        }
    }

    private fun write(file: Path, json: JsonObject) {
        try {
            Files.createDirectories(file.parent)
            Files.writeString(file, gson.toJson(json))
        } catch (e: java.io.IOException) {
            logger.warning("Could not write ${file.fileName}: ${e.message}")
        }
    }

    private fun JsonObject.obj(k: String): JsonObject = get(k)?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
    private fun JsonObject.int(k: String, d: Int) = get(k)?.takeIf { it.isJsonPrimitive }?.asInt ?: d
    private fun JsonObject.dbl(k: String, d: Double) = get(k)?.takeIf { it.isJsonPrimitive }?.asDouble ?: d
    private fun JsonObject.flt(k: String, d: Float) = get(k)?.takeIf { it.isJsonPrimitive }?.asFloat ?: d
    private fun JsonObject.str(k: String, d: String) = get(k)?.takeIf { it.isJsonPrimitive }?.asString ?: d
    private fun JsonObject.bool(k: String, d: Boolean) = get(k)?.takeIf { it.isJsonPrimitive }?.asBoolean ?: d
}
