package app.oryvexdt.desktop

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.zip.GZIPOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopCoreTest {
    @Test
    fun decodesOryvexdtAndNormalizesLegacyGoogleFrontRoute() {
        val sampleJson = """{"session_id":"abc123","secret":"base64:test","route":{"mode":"google-front"}}"""
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(sampleJson.toByteArray(StandardCharsets.UTF_8)) }
        val encoded = "oryvexdt:" + Base64.getUrlEncoder().withoutPadding().encodeToString(baos.toByteArray())

        val decoded = JSONObject(ProfileCodec.decodeProfileToJson(encoded))
        assertEquals("abc123", decoded.getString("session_id"))
        assertEquals(ROUTE_GOOGLE_FRONT, decoded.getJSONObject("route").getString("mode"))
    }

    @Test
    fun redactsSecretsFromLogs() {
        val line = """{"refresh_token":"1//secret","client_secret":"GOCSPX-xyz"}"""
        val redacted = ProfileCodec.redactSecrets(line)
        assertFalse(redacted.contains("1//secret"))
        assertFalse(redacted.contains("GOCSPX-xyz"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun profileStoreImportsAndDeletesCleanly() {
        val dir = Files.createTempDirectory("oryvexdt-desktop-test").toFile()
        val store = ProfileStore(dir)
        val raw = """{"session_id":"s1","secret":"base64:abc","route":{"mode":"direct"}}"""

        val afterImport = store.importProfile("Home Tunnel", raw, ROUTE_DIRECT)
        assertEquals(1, afterImport.profiles.size)
        assertEquals("Home Tunnel", afterImport.profiles[0].name)
        assertEquals(ROUTE_DIRECT, afterImport.profiles[0].routeMode)

        val afterDelete = store.deleteProfile(afterImport.profiles[0].id)
        assertTrue(afterDelete.profiles.isEmpty())
    }
}
