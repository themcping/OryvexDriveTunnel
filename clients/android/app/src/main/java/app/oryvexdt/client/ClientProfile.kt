package app.oryvexdt.client

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.UUID

data class ClientProfile(
    val id: String = "profile-${UUID.randomUUID()}",
    val name: String,
    val rawConfig: String,
    val socksPort: Int,
    val httpPort: Int,
    val shareLan: Boolean,
    val connectionMode: String,
    val routeMode: String,
    val sessionId: String,
    val driveSpace: String,
    val driveFolderId: String,
    val performance: PerformanceSettings = PerformanceSettings.recommended(),
    val vpnAppMode: String = VPN_APPS_ALL,
    val vpnAllowedApps: List<String> = emptyList(),
    val vpnExcludedApps: List<String> = emptyList(),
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
) {
    val needsLanPasswordMigration: Boolean
        get() = shareLan && lanPassword.trim().length < MIN_LAN_PASSWORD_LENGTH

    val lanShareActive: Boolean
        get() = shareLan && lanPassword.trim().length >= MIN_LAN_PASSWORD_LENGTH

    val socksHost: String
        get() = if (lanShareActive) "0.0.0.0" else "127.0.0.1"

    val socksAddress: String
        get() = "$socksHost:$socksPort"

    val httpHost: String
        get() = if (lanShareActive) "0.0.0.0" else "127.0.0.1"

    val httpAddress: String
        get() = "$httpHost:$httpPort"

    val runtimeKey: String
        get() = listOf(id, rawConfig, socksAddress, httpAddress, lanPassword, routeMode, connectionMode, performance.runtimeKey,
            vpnAppMode, vpnAllowedApps.sorted().joinToString(","), vpnExcludedApps.sorted().joinToString(","),
            googleIp, frontSni, sniRotation, tlsFragment, fragmentBytes, fragmentDelayMs, utlsProfile, autoScanEdgeIp, timeoutSeconds).joinToString("|")

    fun withLanSharing(enabled: Boolean, password: String): ClientProfile {
        if (!enabled) {
            return copy(shareLan = false, lanPassword = "")
        }
        val normalized = validateLanPassword(password)
        return copy(shareLan = true, lanPassword = normalized)
    }

    fun withRenewedConfig(newRawConfig: String): ClientProfile {
        val originalIdentity = OryvexDTConfig.parse(rawConfig)
        val renewedIdentity = OryvexDTConfig.parse(newRawConfig)
        require(originalIdentity.secret.isNotBlank() && originalIdentity.secret == renewedIdentity.secret) {
            "This config has a different tunnel secret. Add it as a new profile instead."
        }
        require(originalIdentity.oauthClientId.isNotBlank() &&
            originalIdentity.oauthClientId == renewedIdentity.oauthClientId) {
            "This config has a different OAuth client ID. Add it as a new profile instead."
        }
        require(originalIdentity.transport == renewedIdentity.transport) {
            "This config uses a different OryvexDriveTunnel transport version. Add it as a new profile instead."
        }
        val renewed = fromRawConfig(
            name = name,
            rawConfig = newRawConfig,
            socksPort = socksPort,
            httpPort = httpPort,
            shareLan = shareLan,
            connectionMode = connectionMode,
            id = id,
        )
        require(renewed.sessionId == sessionId && renewed.driveSpace == driveSpace &&
            renewed.driveFolderId == driveFolderId) {
            "This config belongs to a different OryvexDriveTunnel session or Drive mailbox."
        }
        require(renewed.rawConfig != rawConfig) { "This profile is already using that config." }
        return renewed.copy(
            routeMode = routeMode,
            performance = performance,
            vpnAppMode = vpnAppMode,
            vpnAllowedApps = vpnAllowedApps,
            vpnExcludedApps = vpnExcludedApps,
            lanPassword = lanPassword,
            googleIp = googleIp,
            frontSni = frontSni,
            sniRotation = sniRotation,
            tlsFragment = tlsFragment,
            fragmentBytes = fragmentBytes,
            fragmentDelayMs = fragmentDelayMs,
            utlsProfile = utlsProfile,
            autoScanEdgeIp = autoScanEdgeIp,
            timeoutSeconds = timeoutSeconds,
        )
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("rawConfig", rawConfig)
        .put("socksPort", socksPort)
        .put("httpPort", httpPort)
        .put("shareLan", shareLan)
        .put("connectionMode", connectionMode)
        .put("routeMode", routeMode)
        .put("sessionId", sessionId)
        .put("driveSpace", driveSpace)
        .put("driveFolderId", driveFolderId)
        .put("performance", performance.toJson())
        .put("vpnAppMode", vpnAppMode)
        .put("vpnAllowedApps", JSONArray(vpnAllowedApps))
        .put("vpnExcludedApps", JSONArray(vpnExcludedApps))
        .put("lanPassword", lanPassword)
        .put("googleIp", googleIp)
        .put("frontSni", frontSni)
        .put("sniRotation", sniRotation)
        .put("tlsFragment", tlsFragment)
        .put("fragmentBytes", fragmentBytes)
        .put("fragmentDelayMs", fragmentDelayMs)
        .put("utlsProfile", utlsProfile)
        .put("autoScanEdgeIp", autoScanEdgeIp)
        .put("timeoutSeconds", timeoutSeconds)

    companion object {
        fun fromRawConfig(
            name: String,
            rawConfig: String,
            socksPort: Int,
            shareLan: Boolean,
            connectionMode: String = CONNECTION_MODE_VPN,
            id: String = "profile-${UUID.randomUUID()}",
            httpPort: Int = 0,
        ): ClientProfile {
            val parsed = OryvexDTConfig.parse(rawConfig)
            require(parsed.sessionId.isNotBlank() && parsed.secret.isNotBlank() &&
                parsed.oauthClientId.isNotBlank()) {
                "Config is missing its OryvexDriveTunnel tunnel identity or Google OAuth client ID"
            }
            val normalizedSocksPort = validateSocksPort(socksPort)
            val normalizedHttpPort = validateHttpPort(
                if (httpPort == 0) defaultHttpPortFor(normalizedSocksPort) else httpPort,
                normalizedSocksPort,
            )
            require(parsed.driveSpace == "appDataFolder" || parsed.driveFolderId.isNotBlank()) {
                "Config is missing a Drive mailbox"
            }
            return ClientProfile(
                id = id,
                name = name.ifBlank { "OryvexDriveTunnel profile" },
                rawConfig = OryvexDTConfig.normalizeRaw(rawConfig),
                socksPort = normalizedSocksPort,
                httpPort = normalizedHttpPort,
                shareLan = shareLan,
                connectionMode = normalizeConnectionMode(connectionMode),
                routeMode = parsed.routeMode,
                sessionId = parsed.sessionId,
                driveSpace = parsed.driveSpace,
                driveFolderId = parsed.driveFolderId,
                performance = PerformanceSettings.recommended(),
            )
        }

        fun fromJson(json: JSONObject): ClientProfile {
            val socksPort = json.optInt("socksPort", DEFAULT_SOCKS_PORT)
                .coerceIn(MIN_SOCKS_PORT, MAX_SOCKS_PORT)
            val storedHttpPort = json.optInt("httpPort", defaultHttpPortFor(socksPort))
                .coerceIn(MIN_SOCKS_PORT, MAX_SOCKS_PORT)
            val httpPort = if (storedHttpPort == socksPort) {
                defaultHttpPortFor(socksPort)
            } else {
                storedHttpPort
            }
            fun packages(key: String): List<String> {
                val array = json.optJSONArray(key) ?: return emptyList()
                return (0 until array.length()).mapNotNull { (array.opt(it) as? String)?.trim() }
                    .filter { it.isNotEmpty() }.distinct()
            }
            // Read profiles from earlier OryvexDriveTunnel versions and the split-tunneling preview.
            val legacyInclude = json.optString("splitTunnelingMode") == "proxy"
            val legacyMode = when {
                !json.optBoolean("splitTunnelingEnabled", false) -> VPN_APPS_ALL
                legacyInclude -> VPN_APPS_SELECTED
                else -> VPN_APPS_EXCLUDED
            }
            val legacyPackages = packages("splitTunnelingApps")
            return ClientProfile(
                id = json.getString("id"),
                name = json.getString("name"),
                rawConfig = json.getString("rawConfig"),
                socksPort = socksPort,
                httpPort = httpPort,
                shareLan = json.optBoolean("shareLan", false),
                connectionMode = normalizeConnectionMode(json.optString("connectionMode", CONNECTION_MODE_VPN)),
                routeMode = json.optString("routeMode", ROUTE_GOOGLE_FRONT),
                sessionId = json.optString("sessionId"),
                driveSpace = json.optString("driveSpace", json.optString("space")),
                driveFolderId = json.optString("driveFolderId"),
                performance = PerformanceSettings.fromJson(json.optJSONObject("performance")),
                vpnAppMode = normalizeVpnAppMode(json.optString("vpnAppMode", legacyMode)),
                vpnAllowedApps = if (json.has("vpnAllowedApps")) packages("vpnAllowedApps")
                    else if (legacyInclude) legacyPackages else emptyList(),
                vpnExcludedApps = if (json.has("vpnExcludedApps")) packages("vpnExcludedApps")
                    else if (!legacyInclude) legacyPackages else emptyList(),
                lanPassword = json.optString("lanPassword", "").trim(),
                googleIp = json.optString("googleIp", "").trim(),
                frontSni = json.optString("frontSni", "www.google.com").trim().ifBlank { "www.google.com" },
                sniRotation = json.optBoolean("sniRotation", true),
                tlsFragment = json.optBoolean("tlsFragment", false),
                fragmentBytes = json.optInt("fragmentBytes", 40).coerceIn(8, 512),
                fragmentDelayMs = json.optInt("fragmentDelayMs", 15).coerceIn(0, 200),
                utlsProfile = json.optString("utlsProfile", "chrome").trim().ifBlank { "chrome" },
                autoScanEdgeIp = json.optBoolean("autoScanEdgeIp", false),
                timeoutSeconds = json.optInt("timeoutSeconds", 240).coerceIn(30, 600),
            )
        }

        const val CONNECTION_MODE_PROXY = "proxy"
        const val CONNECTION_MODE_VPN = "vpn"
        const val ROUTE_AUTO = "auto"
        const val ROUTE_GOOGLE_FRONT = "google_front_pinned"
        const val ROUTE_GOOGLE_EDGE = "google_edge"
        const val ROUTE_GOOGLE_STEALTH = "google_stealth"
        const val ROUTE_DIRECT = "direct"
        const val VPN_APPS_ALL = "all"
        const val VPN_APPS_SELECTED = "selected"
        const val VPN_APPS_EXCLUDED = "excluded"
        const val DEFAULT_SOCKS_PORT = 18080
        const val DEFAULT_HTTP_PORT = 18081
        const val MIN_SOCKS_PORT = 1024
        const val MAX_SOCKS_PORT = 65535
        const val DEFAULT_LAN_USERNAME = "oryvexdt"
        const val MIN_LAN_PASSWORD_LENGTH = 8
        private const val LAN_PASSWORD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"

        fun normalizeConnectionMode(value: String): String =
            if (value == CONNECTION_MODE_PROXY) CONNECTION_MODE_PROXY else CONNECTION_MODE_VPN

        fun normalizeVpnAppMode(value: String): String =
            if (value == VPN_APPS_SELECTED || value == VPN_APPS_EXCLUDED) value else VPN_APPS_ALL

        fun validateSocksPort(port: Int): Int {
            require(port in MIN_SOCKS_PORT..MAX_SOCKS_PORT) {
                "Local SOCKS port must be between $MIN_SOCKS_PORT and $MAX_SOCKS_PORT"
            }
            return port
        }

        fun validateHttpPort(port: Int, socksPort: Int): Int {
            require(port in MIN_SOCKS_PORT..MAX_SOCKS_PORT) {
                "Local HTTP proxy port must be between $MIN_SOCKS_PORT and $MAX_SOCKS_PORT"
            }
            require(port != socksPort) {
                "Local HTTP proxy port must be different from the SOCKS port"
            }
            return port
        }

        fun validateLanPassword(password: String): String {
            val trimmed = password.trim()
            require(trimmed.length >= MIN_LAN_PASSWORD_LENGTH) {
                "LAN sharing password must be at least $MIN_LAN_PASSWORD_LENGTH characters"
            }
            return trimmed
        }

        fun generateLanPassword(length: Int = 16): String {
            val random = SecureRandom()
            return buildString(length) {
                repeat(length) {
                    append(LAN_PASSWORD_ALPHABET[random.nextInt(LAN_PASSWORD_ALPHABET.length)])
                }
            }
        }

        private fun defaultHttpPortFor(socksPort: Int): Int =
            if (socksPort == DEFAULT_HTTP_PORT) DEFAULT_HTTP_PORT + 1 else DEFAULT_HTTP_PORT
    }
}

data class PerformanceSettings(
    val preset: String,
    val pollMs: Int,
    val uploadConcurrency: Int,
    val downloadConcurrency: Int,
    val burstPoll: Boolean,
    val burstPollMs: Int,
    val burstPollWindowMs: Int,
) {
    val runtimeKey: String
        get() = listOf(preset, pollMs, uploadConcurrency, downloadConcurrency, burstPoll, burstPollMs, burstPollWindowMs)
            .joinToString(":")

    fun toJson(): JSONObject = JSONObject()
        .put("preset", preset)
        .put("pollMs", pollMs)
        .put("uploadConcurrency", uploadConcurrency)
        .put("downloadConcurrency", downloadConcurrency)
        .put("burstPoll", burstPoll)
        .put("burstPollMs", burstPollMs)
        .put("burstPollWindowMs", burstPollWindowMs)

    companion object {
        const val PRESET_LOWER_USAGE = "lower_usage"
        const val PRESET_RECOMMENDED = "recommended"
        const val PRESET_RESPONSIVE = "responsive"
        const val PRESET_BULK_TRANSFER = "bulk_transfer"
        const val PRESET_CUSTOM = "custom"
        const val CUSTOM_MIN_POLL_MS = 250
        const val CUSTOM_MAX_UPLOAD_WORKERS = 64
        const val CUSTOM_MAX_DOWNLOAD_WORKERS = 64

        fun lowerUsage(): PerformanceSettings = PerformanceSettings(
            preset = PRESET_LOWER_USAGE,
            pollMs = 2000,
            uploadConcurrency = 4,
            downloadConcurrency = 8,
            burstPoll = false,
            burstPollMs = 75,
            burstPollWindowMs = 5000,
        )

        fun recommended(): PerformanceSettings = PerformanceSettings(
            preset = PRESET_RECOMMENDED,
            pollMs = 1000,
            uploadConcurrency = 8,
            downloadConcurrency = 16,
            burstPoll = false,
            burstPollMs = 75,
            burstPollWindowMs = 5000,
        )

        fun responsive(): PerformanceSettings = PerformanceSettings(
            preset = PRESET_RESPONSIVE,
            pollMs = 1000,
            uploadConcurrency = 8,
            downloadConcurrency = 16,
            burstPoll = true,
            burstPollMs = 75,
            burstPollWindowMs = 5000,
        )

        fun bulkTransfer(): PerformanceSettings = PerformanceSettings(
            preset = PRESET_BULK_TRANSFER,
            pollMs = 1000,
            uploadConcurrency = 16,
            downloadConcurrency = 32,
            burstPoll = false,
            burstPollMs = 75,
            burstPollWindowMs = 5000,
        )

        fun fromJson(json: JSONObject?): PerformanceSettings {
            if (json == null) return recommended()
            val preset = json.optString("preset", PRESET_RECOMMENDED)
            if (preset != PRESET_CUSTOM) {
                return forPreset(preset)
            }
            return PerformanceSettings(
                preset = PRESET_CUSTOM,
                pollMs = json.optInt("pollMs", 1000).coerceIn(CUSTOM_MIN_POLL_MS, 60000),
                uploadConcurrency = json.optInt("uploadConcurrency", 8).coerceIn(1, CUSTOM_MAX_UPLOAD_WORKERS),
                downloadConcurrency = json.optInt("downloadConcurrency", 16).coerceIn(1, CUSTOM_MAX_DOWNLOAD_WORKERS),
                burstPoll = json.optBoolean("burstPoll", false),
                burstPollMs = json.optInt("burstPollMs", 75).coerceIn(25, 1000),
                burstPollWindowMs = json.optInt("burstPollWindowMs", 5000).coerceIn(1000, 30000),
            )
        }

        fun forPreset(preset: String): PerformanceSettings = when (preset) {
            PRESET_LOWER_USAGE -> lowerUsage()
            PRESET_RESPONSIVE -> responsive()
            PRESET_BULK_TRANSFER -> bulkTransfer()
            PRESET_CUSTOM -> recommended().copy(preset = PRESET_CUSTOM)
            else -> recommended()
        }
    }
}
