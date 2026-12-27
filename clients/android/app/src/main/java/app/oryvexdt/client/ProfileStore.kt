package app.oryvexdt.client

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import org.json.JSONArray

class ProfileStore internal constructor(
    private val prefs: SharedPreferences,
    private val legacyPrefsProvider: () -> SharedPreferences?,
    private val clearLegacy: () -> Unit,
    private val filesDir: File,
) {
    constructor(context: Context) : this(
        prefs = createEncryptedPreferences(context),
        legacyPrefsProvider = { context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE) },
        clearLegacy = { clearLegacyPreferences(context.applicationContext ?: context) },
        filesDir = context.filesDir,
    )

    init {
        migrateLegacyPreferencesIfNeeded()
    }

    fun listProfiles(): List<ClientProfile> {
        val raw = prefs.getString(KEY_PROFILES, "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        return buildList {
            for (index in 0 until array.length()) {
                runCatching {
                    add(ClientProfile.fromJson(array.getJSONObject(index)))
                }
            }
        }
    }

    fun selectedProfileId(): String? = prefs.getString(KEY_SELECTED, null)

    fun selectedProfile(): ClientProfile? {
        val profiles = listProfiles()
        val selected = selectedProfileId()
        return profiles.firstOrNull { it.id == selected } ?: profiles.firstOrNull()
    }

    fun saveProfile(profile: ClientProfile, makeSelected: Boolean = false) {
        val current = listProfiles()
        val previous = current.firstOrNull { it.id == profile.id }
        val next = if (previous != null) {
            current.map { if (it.id == profile.id) profile else it }
        } else {
            current + profile
        }
        val selected = if (makeSelected) profile.id else {
            selectedProfileId()?.takeIf { id -> next.any { it.id == id } } ?: next.firstOrNull()?.id
        }
        val array = JSONArray()
        next.forEach { array.put(it.toJson()) }
        prefs.edit()
            .putString(KEY_PROFILES, array.toString())
            .putString(KEY_SELECTED, selected)
            .apply()
        if (previous != null && previous.rawConfig != profile.rawConfig) {
            deleteLegacyRuntimeProfiles(filesDir, profile.id)
        }
    }

    fun selectProfile(profileId: String?) {
        prefs.edit().putString(KEY_SELECTED, profileId).apply()
    }

    fun deleteProfile(profileId: String) {
        val current = listProfiles()
        val next = current.filterNot { it.id == profileId }
        val nextSelected = if (selectedProfileId() == profileId) next.firstOrNull()?.id else selectedProfileId()
        val array = JSONArray()
        next.forEach { array.put(it.toJson()) }
        prefs.edit()
            .putString(KEY_PROFILES, array.toString())
            .putString(KEY_SELECTED, nextSelected)
            .apply()
        if (current.isNotEmpty() && next.isEmpty()) {
            deleteAllLegacyRuntimeProfiles(filesDir)
        } else {
            deleteLegacyRuntimeProfiles(filesDir, profileId)
        }
    }

    fun deleteAll() {
        prefs.edit().clear().apply()
        clearLegacy()
        deleteAllLegacyRuntimeProfiles(filesDir)
    }

    private fun migrateLegacyPreferencesIfNeeded() {
        val existingRaw = prefs.getString(KEY_PROFILES, null)
        if (!existingRaw.isNullOrBlank() && existingRaw != "[]") {
            return
        }
        val legacy = legacyPrefsProvider() ?: return
        val legacyRaw = legacy.getString(KEY_PROFILES, null)
        val legacySelected = legacy.getString(KEY_SELECTED, null)
        if (legacyRaw.isNullOrBlank() && legacySelected.isNullOrBlank()) {
            return
        }
        val editor = prefs.edit()
        if (!legacyRaw.isNullOrBlank()) {
            editor.putString(KEY_PROFILES, legacyRaw)
        }
        if (!legacySelected.isNullOrBlank()) {
            editor.putString(KEY_SELECTED, legacySelected)
        }
        if (editor.commit()) {
            clearLegacy()
        }
    }

    private companion object {
        const val PREFS_NAME = "oryvexdt_profiles_encrypted"
        const val LEGACY_PREFS_NAME = "oryvexdt_profiles"
        const val KEY_PROFILES = "profiles"
        const val KEY_SELECTED = "selectedProfileId"

        @Suppress("DEPRECATION")
        fun createEncryptedPreferences(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }

        fun clearLegacyPreferences(context: Context) {
            context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
            context.deleteSharedPreferences(LEGACY_PREFS_NAME)
        }
    }
}
