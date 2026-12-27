package com.nakarat.beta.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "nakarat_prefs")

class AppPreferences(private val context: Context) {
    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val storedClientId = prefs[KEY_CLIENT_ID]
        AppSettings(
            language = AppLanguage.fromTag(prefs[KEY_LANGUAGE]),
            region = prefs[KEY_REGION] ?: "TR",
            onboardingComplete = prefs[KEY_ONBOARDING] ?: false,
            demoMode = prefs[KEY_DEMO] ?: false,
            gameMode = if (prefs[KEY_GAME_MODE] == GameMode.SHORT_PREVIEWS.name) {
                GameMode.SHORT_PREVIEWS
            } else {
                GameMode.FULL_SONGS
            },
            spotifyClientId = storedClientId?.takeIf { it.isNotBlank() } ?: DEFAULT_SPOTIFY_CLIENT_ID,
            accessToken = prefs[KEY_ACCESS] ?: "",
            refreshToken = prefs[KEY_REFRESH] ?: "",
            tokenExpiryEpochMs = prefs[KEY_EXPIRY] ?: 0L,
            spotifyDisplayName = prefs[KEY_DISPLAY_NAME] ?: "",
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[KEY_LANGUAGE] = language.tag }
    }

    suspend fun setRegion(region: String) {
        context.dataStore.edit { it[KEY_REGION] = region }
    }

    suspend fun setOnboardingComplete(complete: Boolean) {
        context.dataStore.edit { it[KEY_ONBOARDING] = complete }
    }

    suspend fun setDemoMode(enabled: Boolean) {
        context.dataStore.edit { it[KEY_DEMO] = enabled }
    }

    suspend fun setGameMode(mode: GameMode) {
        context.dataStore.edit { it[KEY_GAME_MODE] = mode.name }
    }

    suspend fun setSpotifyClientId(clientId: String) {
        context.dataStore.edit { it[KEY_CLIENT_ID] = clientId.trim() }
    }

    suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        expiryEpochMs: Long,
        displayName: String? = null,
    ) {
        context.dataStore.edit { prefs ->
            prefs[KEY_ACCESS] = accessToken
            if (refreshToken.isNotBlank()) {
                prefs[KEY_REFRESH] = refreshToken
            }
            prefs[KEY_EXPIRY] = expiryEpochMs
            if (!displayName.isNullOrBlank()) {
                prefs[KEY_DISPLAY_NAME] = displayName
            }
        }
    }

    suspend fun savePkceVerifier(verifier: String) {
        context.dataStore.edit { it[KEY_VERIFIER] = verifier }
    }

    suspend fun readPkceVerifier(): String? =
        context.dataStore.data.first()[KEY_VERIFIER]

    suspend fun clearPkceVerifier() {
        context.dataStore.edit { it.remove(KEY_VERIFIER) }
    }

    suspend fun disconnectSpotify() {
        context.dataStore.edit { prefs ->
            prefs.remove(KEY_ACCESS)
            prefs.remove(KEY_REFRESH)
            prefs.remove(KEY_EXPIRY)
            prefs.remove(KEY_DISPLAY_NAME)
        }
    }

    companion object {
        private val KEY_LANGUAGE = stringPreferencesKey("language")
        private val KEY_REGION = stringPreferencesKey("region")
        private val KEY_ONBOARDING = booleanPreferencesKey("onboarding_complete")
        private val KEY_DEMO = booleanPreferencesKey("demo_mode")
        private val KEY_GAME_MODE = stringPreferencesKey("game_mode")
        private val KEY_CLIENT_ID = stringPreferencesKey("spotify_client_id")
        private val KEY_ACCESS = stringPreferencesKey("spotify_access_token")
        private val KEY_REFRESH = stringPreferencesKey("spotify_refresh_token")
        private val KEY_EXPIRY = longPreferencesKey("spotify_token_expiry")
        private val KEY_DISPLAY_NAME = stringPreferencesKey("spotify_display_name")
        private val KEY_VERIFIER = stringPreferencesKey("spotify_pkce_verifier")
    }
}
