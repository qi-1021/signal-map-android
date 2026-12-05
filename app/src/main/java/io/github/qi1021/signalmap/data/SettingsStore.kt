package io.github.qi1021.signalmap.data

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.qi1021.signalmap.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "signal_map_settings")

class SettingsStore(private val context: Context) {
    private object Keys {
        val serverUrl = stringPreferencesKey("server_url")
        val uploadEnabled = booleanPreferencesKey("upload_enabled")
        val sessionCapMb = intPreferencesKey("session_cap_mb")
        val continuousIntervalSec = intPreferencesKey("continuous_interval_sec")
        val mapStyleUrl = stringPreferencesKey("map_style_url")
        val contributorId = stringPreferencesKey("contributor_id")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            serverUrl = prefs[Keys.serverUrl] ?: defaultServerUrl(),
            uploadEnabled = prefs[Keys.uploadEnabled] ?: false,
            sessionCapMb = prefs[Keys.sessionCapMb] ?: 100,
            continuousIntervalSec = prefs[Keys.continuousIntervalSec] ?: 30,
            mapStyleUrl = prefs[Keys.mapStyleUrl] ?: DEFAULT_MAP_STYLE,
            contributorId = prefs[Keys.contributorId],
        )
    }

    suspend fun snapshot(): AppSettings = settings.first()

    suspend fun setServerUrl(value: String) {
        context.dataStore.edit { it[Keys.serverUrl] = value.trim().trimEnd('/') }
    }

    suspend fun setUploadEnabled(value: Boolean) {
        context.dataStore.edit { it[Keys.uploadEnabled] = value }
    }

    suspend fun setSessionCapMb(value: Int) {
        context.dataStore.edit { it[Keys.sessionCapMb] = value.coerceIn(5, 2000) }
    }

    suspend fun setContinuousIntervalSec(value: Int) {
        context.dataStore.edit { it[Keys.continuousIntervalSec] = value.coerceIn(5, 300) }
    }

    suspend fun setMapStyleUrl(value: String) {
        context.dataStore.edit { it[Keys.mapStyleUrl] = value.trim() }
    }

    suspend fun setContributorId(value: String) {
        context.dataStore.edit { it[Keys.contributorId] = value }
    }

    suspend fun clearContributorId() {
        context.dataStore.edit { it.remove(Keys.contributorId) }
    }

    companion object {
        const val DEFAULT_MAP_STYLE = "builtin://amap"

        fun defaultServerUrl(): String =
            if (Build.FINGERPRINT.contains("generic") || Build.PRODUCT.contains("sdk")) {
                "http://10.0.2.2:8080"
            } else {
                "http://127.0.0.1:18080"
            }
    }
}
