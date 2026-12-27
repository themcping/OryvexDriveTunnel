package app.oryvexdt.client

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientProfileLanSharingTest {
    private fun baseProfile(shareLan: Boolean = false, lanPassword: String = ""): ClientProfile =
        ClientProfile(
            id = "profile-lan-test",
            name = "LAN Test",
            rawConfig = """{"session_id":"0123456789abcdef0123456789abcdef","secret":"base64:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=","google":{"client_id":"000000000000-synthetic.apps.googleusercontent.com","space":"appDataFolder"}}""",
            socksPort = ClientProfile.DEFAULT_SOCKS_PORT,
            httpPort = ClientProfile.DEFAULT_HTTP_PORT,
            shareLan = shareLan,
            connectionMode = ClientProfile.CONNECTION_MODE_PROXY,
            routeMode = ClientProfile.ROUTE_GOOGLE_FRONT,
            sessionId = "0123456789abcdef0123456789abcdef",
            driveSpace = "appDataFolder",
            driveFolderId = "",
            lanPassword = lanPassword,
        )

    @Test
    fun loopbackModePreservesNoPasswordDefault() {
        val profile = baseProfile(shareLan = false)
        assertFalse(profile.lanShareActive)
        assertFalse(profile.needsLanPasswordMigration)
        assertEquals("127.0.0.1", profile.socksHost)
        assertEquals("127.0.0.1", profile.httpHost)
    }

    @Test
    fun enablingLanSharingRequiresNonBlankPasswordOfMinimumLength() {
        val profile = baseProfile()
        assertThrows(IllegalArgumentException::class.java) {
            profile.withLanSharing(enabled = true, password = "")
        }
        assertThrows(IllegalArgumentException::class.java) {
            profile.withLanSharing(enabled = true, password = "   ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            profile.withLanSharing(enabled = true, password = "short77")
        }

        val enabled = profile.withLanSharing(enabled = true, password = "synthetic-lan-pass")
        assertTrue(enabled.shareLan)
        assertTrue(enabled.lanShareActive)
        assertFalse(enabled.needsLanPasswordMigration)
        assertEquals("0.0.0.0", enabled.socksHost)
        assertEquals("0.0.0.0", enabled.httpHost)
        assertEquals("synthetic-lan-pass", enabled.lanPassword)
    }

    @Test
    fun legacyPreFixLanProfileRequiresPasswordMigrationAndStaysLoopback() {
        val preFixJson = JSONObject()
            .put("id", "profile-legacy-lan")
            .put("name", "Legacy LAN")
            .put("rawConfig", """{"session_id":"0123456789abcdef0123456789abcdef","secret":"base64:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=","google":{"client_id":"000000000000-synthetic.apps.googleusercontent.com","space":"appDataFolder"}}""")
            .put("socksPort", 18080)
            .put("httpPort", 18081)
            .put("shareLan", true)
            .put("connectionMode", ClientProfile.CONNECTION_MODE_PROXY)
            .put("routeMode", ClientProfile.ROUTE_GOOGLE_FRONT)
            .put("sessionId", "0123456789abcdef0123456789abcdef")
            .put("driveSpace", "appDataFolder")
            .put("driveFolderId", "")

        val loaded = ClientProfile.fromJson(preFixJson)
        assertTrue(loaded.shareLan)
        assertTrue(loaded.needsLanPasswordMigration)
        assertFalse(loaded.lanShareActive)
        assertEquals("127.0.0.1", loaded.socksHost)
        assertEquals("127.0.0.1", loaded.httpHost)

        val migrated = loaded.withLanSharing(enabled = true, password = "synthetic-migrated-pass")
        assertTrue(migrated.lanShareActive)
        assertFalse(migrated.needsLanPasswordMigration)
        assertEquals("0.0.0.0", migrated.socksHost)
        assertEquals("0.0.0.0", migrated.httpHost)
    }
}
