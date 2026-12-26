package app.oryvexdt.client

import android.content.SharedPreferences
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProfileStoreEncryptionTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun savedProfileIsEncryptedOnDisk() {
        val secret = "base64:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        val oauthClientId = "000000000000-syntheticclientid000000000000.apps.googleusercontent.com"
        val profile = syntheticProfile(id = "profile-enc-1", name = "Encrypted", secret = secret, oauthClientId = oauthClientId)

        val encryptedPrefs = AesGcmSharedPreferences()
        val legacyPrefs = InMemorySharedPreferences()
        val store = ProfileStore(
            prefs = encryptedPrefs,
            legacyPrefsProvider = { legacyPrefs },
            clearLegacy = { legacyPrefs.edit().clear().commit() },
            filesDir = tempFolder.root,
        )
        store.saveProfile(profile, makeSelected = true)

        assertEquals(1, store.listProfiles().size)
        assertEquals(profile.rawConfig, store.selectedProfile()?.rawConfig)

        val rawBacking = encryptedPrefs.rawBackingSnapshot()
        assertTrue("encrypted backing store must be non-empty", rawBacking.isNotBlank())
        assertFalse("raw backing prefs must not contain plaintext tunnel secret", rawBacking.contains(secret))
        assertFalse("raw backing prefs must not contain plaintext OAuth client ID", rawBacking.contains(oauthClientId))
    }

    @Test
    fun legacyPlaintextProfileMigratesAndRemovesPlaintextSecret() {
        val secret = "base64:BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="
        val oauthClientId = "111111111111-syntheticlegacy000000000000.apps.googleusercontent.com"
        val legacyProfile = syntheticProfile(id = "profile-legacy-1", name = "Legacy", secret = secret, oauthClientId = oauthClientId)

        val encryptedPrefs = AesGcmSharedPreferences()
        val legacyPrefs = InMemorySharedPreferences()
        legacyPrefs.edit()
            .putString("profiles", JSONArray().put(legacyProfile.toJson()).toString())
            .putString("selectedProfileId", legacyProfile.id)
            .commit()

        var legacyDeleted = false
        val store = ProfileStore(
            prefs = encryptedPrefs,
            legacyPrefsProvider = { legacyPrefs },
            clearLegacy = {
                legacyPrefs.edit().clear().commit()
                legacyDeleted = true
            },
            filesDir = tempFolder.root,
        )

        val loaded = store.listProfiles()
        assertEquals(1, loaded.size)
        assertEquals(legacyProfile.id, store.selectedProfile()?.id)
        assertEquals(legacyProfile.rawConfig, store.selectedProfile()?.rawConfig)
        assertTrue("legacy plaintext preferences must be cleared and deleted", legacyDeleted)
        assertFalse(legacyPrefs.contains("profiles"))
        assertFalse(legacyPrefs.all.toString().contains(secret))
        assertFalse(legacyPrefs.all.toString().contains(oauthClientId))
    }

    @Test
    fun migrationIsIdempotentAcrossReinstantiation() {
        val secret = "base64:CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC="
        val oauthClientId = "222222222222-syntheticidemp00000000000000.apps.googleusercontent.com"
        val original = syntheticProfile(id = "profile-idem-1", name = "Original", secret = secret, oauthClientId = oauthClientId)

        val encryptedPrefs = AesGcmSharedPreferences()
        val legacyPrefs = InMemorySharedPreferences()
        legacyPrefs.edit()
            .putString("profiles", JSONArray().put(original.toJson()).toString())
            .putString("selectedProfileId", original.id)
            .commit()

        val firstStore = ProfileStore(
            prefs = encryptedPrefs,
            legacyPrefsProvider = { legacyPrefs },
            clearLegacy = { legacyPrefs.edit().clear().commit() },
            filesDir = tempFolder.root,
        )
        assertEquals(1, firstStore.listProfiles().size)

        val updated = original.copy(name = "Renamed")
        firstStore.saveProfile(updated, makeSelected = true)

        val secondStore = ProfileStore(
            prefs = encryptedPrefs,
            legacyPrefsProvider = { legacyPrefs },
            clearLegacy = { legacyPrefs.edit().clear().commit() },
            filesDir = tempFolder.root,
        )
        val profiles = secondStore.listProfiles()
        assertEquals(1, profiles.size)
        assertEquals("Renamed", profiles.single().name)
        assertNotNull(secondStore.selectedProfile())
    }

    private fun syntheticProfile(id: String, name: String, secret: String, oauthClientId: String): ClientProfile {
        val rawConfig = """{"session_id":"0123456789abcdef0123456789abcdef","secret":"$secret","google":{"client_id":"$oauthClientId","refresh_token":"fake-test-tok","space":"appDataFolder"}}"""
        return ClientProfile(
            id = id,
            name = name,
            rawConfig = rawConfig,
            socksPort = ClientProfile.DEFAULT_SOCKS_PORT,
            httpPort = ClientProfile.DEFAULT_HTTP_PORT,
            shareLan = false,
            connectionMode = ClientProfile.CONNECTION_MODE_VPN,
            routeMode = ClientProfile.ROUTE_GOOGLE_FRONT,
            sessionId = "0123456789abcdef0123456789abcdef",
            driveSpace = "appDataFolder",
            driveFolderId = "",
        )
    }

    private open class InMemorySharedPreferences : SharedPreferences {
        protected val store = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = store.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? =
            if (key != null && store.containsKey(key)) store[key] as? String else defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = (store[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (store[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (store[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (store[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = key != null && store.containsKey(key)
        override fun edit(): SharedPreferences.Editor = MapEditor()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        protected open fun encodeKey(key: String): String = key
        protected open fun encodeValue(value: String): String = value
        protected open fun decodeValue(value: String): String = value

        private inner class MapEditor : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearRequested = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }
            override fun clear(): SharedPreferences.Editor = apply { clearRequested = true }

            override fun commit(): Boolean {
                if (clearRequested) {
                    store.clear()
                }
                for ((k, v) in pending) {
                    val ek = encodeKey(k)
                    if (v == null) {
                        store.remove(ek)
                    } else if (v is String) {
                        store[ek] = encodeValue(v)
                    } else {
                        store[ek] = v
                    }
                }
                return true
            }

            override fun apply() {
                commit()
            }
        }
    }

    private class AesGcmSharedPreferences : InMemorySharedPreferences() {
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        private val rng = SecureRandom()

        override fun encodeKey(key: String): String =
            Base64.getEncoder().encodeToString("enc:$key".toByteArray(StandardCharsets.UTF_8))

        override fun encodeValue(value: String): String {
            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val ct = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
            return Base64.getEncoder().encodeToString(iv + ct)
        }

        override fun decodeValue(value: String): String {
            val raw = Base64.getDecoder().decode(value)
            val iv = raw.copyOfRange(0, 12)
            val ct = raw.copyOfRange(12, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            return String(cipher.doFinal(ct), StandardCharsets.UTF_8)
        }

        override fun getString(key: String?, defValue: String?): String? {
            if (key == null) return defValue
            val encoded = store[encodeKey(key)] as? String ?: return defValue
            return decodeValue(encoded)
        }

        override fun contains(key: String?): Boolean = key != null && store.containsKey(encodeKey(key))

        fun rawBackingSnapshot(): String = store.entries.joinToString("\n") { "${it.key}=${it.value}" }
    }
}
