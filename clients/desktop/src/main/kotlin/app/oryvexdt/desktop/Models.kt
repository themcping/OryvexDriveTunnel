package app.oryvexdt.desktop

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream

const val ROUTE_AUTO = "auto"
const val ROUTE_GOOGLE_FRONT = "google_front_pinned"
const val ROUTE_GOOGLE_EDGE = "google_edge"
const val ROUTE_GOOGLE_STEALTH = "google_stealth"
const val ROUTE_DIRECT = "direct"
const val MODE_PROXY = "proxy"
const val MODE_SYSTEM_PROXY = "system_proxy"

data class Profile(
    val id: String,
    val name: String,
    val configPath: String,
    val routeMode: String = ROUTE_GOOGLE_FRONT,
    val socksPort: Int = 18082,
    val httpPort: Int = 18083,
    val shareLan: Boolean = false,
    val lanPassword: String = "",
    val googleIp: String = "",
    val frontSni: String = "www.google.com",
    val sniRotation: Boolean = true,
    val tlsFragment: Boolean = false,
    val fragmentBytes: Int = 40,
    val fragmentDelayMs: Int = 15,
    val utlsProfile: String = "chrome",
    val autoScanEdgeIp: Boolean = false,
    val timeoutSeconds: Int = 240,
)

data class PerformanceConfig(
    val pollMs: Int = 450,
    val burstPoll: Boolean = true,
    val burstPollMs: Int = 120,
    val burstPollWindowMs: Int = 4000,
    val uploadConcurrency: Int = 4,
    val downloadConcurrency: Int = 4,
)

data class DesktopConfig(
    val darkTheme: Boolean = true,
    val connectionMode: String = MODE_PROXY,
    val activeProfileId: String = "",
    val performance: PerformanceConfig = PerformanceConfig(),
    val profiles: List<Profile> = emptyList(),
)

object ProfileCodec {
    private val secretRedactRe = Regex(
        """(?i)("?(?:refresh_token|client_secret|access_token|secret|password)"?\s*[:=]\s*"?)([^"\s,}]+)"""
    )

    fun redactSecrets(line: String): String = secretRedactRe.replace(line, "$1[REDACTED]")

    fun normalizeRouteMode(mode: String?): String = when (mode?.trim()) {
        ROUTE_AUTO -> ROUTE_AUTO
        ROUTE_DIRECT -> ROUTE_DIRECT
        ROUTE_GOOGLE_EDGE -> ROUTE_GOOGLE_EDGE
        ROUTE_GOOGLE_STEALTH -> ROUTE_GOOGLE_STEALTH
        ROUTE_GOOGLE_FRONT, "google_front", "google-front", "", null -> ROUTE_GOOGLE_FRONT
        else -> ROUTE_GOOGLE_FRONT
    }

    fun decodeProfileToJson(rawInput: String): String {
        val trimmed = rawInput.trim()
        require(trimmed.isNotEmpty()) { "Profile text cannot be empty." }

        val jsonText = if (trimmed.startsWith("oryvexdt:")) {
            val payload = trimmed.removePrefix("oryvexdt:").trim()
            val compressed = Base64.getUrlDecoder().decode(payload)
            GZIPInputStream(ByteArrayInputStream(compressed)).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } else {
            trimmed
        }

        val obj = JSONObject(jsonText)
        require(obj.has("session_id") && obj.has("secret")) {
            "Profile JSON is missing required session_id or secret fields."
        }
        val route = obj.optJSONObject("route") ?: JSONObject()
        route.put("mode", normalizeRouteMode(route.optString("mode", ROUTE_GOOGLE_FRONT)))
        obj.put("route", route)
        return obj.toString(2) + "\n"
    }
}

class ProfileStore(private val baseDir: File = defaultDataDir()) {
    private val profilesDir = File(baseDir, "profiles")
    private val configFile = File(baseDir, "desktop-config.json")

    init {
        baseDir.mkdirs()
        profilesDir.mkdirs()
    }

    fun load(): DesktopConfig {
        if (!configFile.isFile) return DesktopConfig()
        return try {
            val root = JSONObject(configFile.readText(StandardCharsets.UTF_8))
            val perfObj = root.optJSONObject("performance") ?: JSONObject()
            val perf = PerformanceConfig(
                pollMs = perfObj.optInt("poll_ms", 450),
                burstPoll = perfObj.optBoolean("burst_poll", true),
                burstPollMs = perfObj.optInt("burst_poll_ms", 120),
                burstPollWindowMs = perfObj.optInt("burst_poll_window_ms", 4000),
                uploadConcurrency = perfObj.optInt("upload_concurrency", 4),
                downloadConcurrency = perfObj.optInt("download_concurrency", 4),
            )
            val arr = root.optJSONArray("profiles") ?: JSONArray()
            val list = mutableListOf<Profile>()
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                val cfgPath = p.optString("config_path", "")
                if (cfgPath.isNotBlank() && File(cfgPath).isFile) {
                    list += Profile(
                        id = p.optString("id", UUID.randomUUID().toString()),
                        name = p.optString("name", "Oryvex Profile"),
                        configPath = cfgPath,
                        routeMode = ProfileCodec.normalizeRouteMode(p.optString("route_mode", ROUTE_GOOGLE_FRONT)),
                        socksPort = p.optInt("socks_port", 18082),
                        httpPort = p.optInt("http_port", 18083),
                        shareLan = p.optBoolean("share_lan", false),
                        lanPassword = p.optString("lan_password", ""),
                        googleIp = p.optString("google_ip", ""),
                        frontSni = p.optString("front_sni", "www.google.com").ifBlank { "www.google.com" },
                        sniRotation = p.optBoolean("sni_rotation", true),
                        tlsFragment = p.optBoolean("tls_fragment", false),
                        fragmentBytes = p.optInt("fragment_bytes", 40).coerceIn(8, 512),
                        fragmentDelayMs = p.optInt("fragment_delay_ms", 15).coerceIn(0, 200),
                        utlsProfile = p.optString("utls_profile", "chrome").ifBlank { "chrome" },
                        autoScanEdgeIp = p.optBoolean("auto_scan_edge_ip", false),
                        timeoutSeconds = p.optInt("timeout_seconds", 240).coerceIn(30, 600),
                    )
                }
            }
            val activeId = root.optString("active_profile_id", "").ifBlank { list.firstOrNull()?.id ?: "" }
            DesktopConfig(
                darkTheme = root.optBoolean("dark_theme", true),
                connectionMode = root.optString("connection_mode", MODE_PROXY).let {
                    if (it == MODE_SYSTEM_PROXY) MODE_SYSTEM_PROXY else MODE_PROXY
                },
                activeProfileId = activeId,
                performance = perf,
                profiles = list,
            )
        } catch (_: Exception) {
            DesktopConfig()
        }
    }

    fun save(cfg: DesktopConfig) {
        baseDir.mkdirs()
        val root = JSONObject()
        root.put("dark_theme", cfg.darkTheme)
        root.put("connection_mode", cfg.connectionMode)
        root.put("active_profile_id", cfg.activeProfileId)
        val perf = JSONObject()
            .put("poll_ms", cfg.performance.pollMs)
            .put("burst_poll", cfg.performance.burstPoll)
            .put("burst_poll_ms", cfg.performance.burstPollMs)
            .put("burst_poll_window_ms", cfg.performance.burstPollWindowMs)
            .put("upload_concurrency", cfg.performance.uploadConcurrency)
            .put("download_concurrency", cfg.performance.downloadConcurrency)
        root.put("performance", perf)
        val arr = JSONArray()
        cfg.profiles.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("config_path", p.configPath)
                    .put("route_mode", ProfileCodec.normalizeRouteMode(p.routeMode))
                    .put("socks_port", p.socksPort)
                    .put("http_port", p.httpPort)
                    .put("share_lan", p.shareLan)
                    .put("lan_password", p.lanPassword)
                    .put("google_ip", p.googleIp)
                    .put("front_sni", p.frontSni)
                    .put("sni_rotation", p.sniRotation)
                    .put("tls_fragment", p.tlsFragment)
                    .put("fragment_bytes", p.fragmentBytes)
                    .put("fragment_delay_ms", p.fragmentDelayMs)
                    .put("utls_profile", p.utlsProfile)
                    .put("auto_scan_edge_ip", p.autoScanEdgeIp)
                    .put("timeout_seconds", p.timeoutSeconds)
            )
        }
        root.put("profiles", arr)
        configFile.writeText(root.toString(2) + "\n", StandardCharsets.UTF_8)
    }

    fun importProfile(
        name: String,
        rawText: String,
        routeMode: String = ROUTE_GOOGLE_FRONT,
        socksPort: Int = 18082,
        httpPort: Int = 18083,
    ): DesktopConfig {
        val normalizedJson = ProfileCodec.decodeProfileToJson(rawText)
        val id = UUID.randomUUID().toString().replace("-", "").take(12)
        val file = File(profilesDir, "$id.json")
        file.writeText(normalizedJson, StandardCharsets.UTF_8)

        val current = load()
        val profile = Profile(
            id = id,
            name = name.trim().ifBlank { "Oryvex Tunnel" },
            configPath = file.absolutePath,
            routeMode = ProfileCodec.normalizeRouteMode(routeMode),
            socksPort = socksPort.coerceIn(1024, 65534),
            httpPort = httpPort.coerceIn(1024, 65535),
        )
        val updated = current.copy(
            activeProfileId = profile.id,
            profiles = current.profiles + profile,
        )
        save(updated)
        return updated
    }

    fun deleteProfile(id: String): DesktopConfig {
        val current = load()
        current.profiles.firstOrNull { it.id == id }?.let { File(it.configPath).delete() }
        val remaining = current.profiles.filterNot { it.id == id }
        val nextActive = if (current.activeProfileId == id) remaining.firstOrNull()?.id ?: "" else current.activeProfileId
        val updated = current.copy(activeProfileId = nextActive, profiles = remaining)
        save(updated)
        return updated
    }

    companion object {
        fun defaultDataDir(): File {
            val os = System.getProperty("os.name").lowercase()
            return if (os.contains("win")) {
                val appData = System.getenv("APPDATA") ?: System.getProperty("user.home")
                File(appData, "OryvexDriveTunnel")
            } else {
                File(System.getProperty("user.home"), ".oryvexdt")
            }
        }
    }
}
