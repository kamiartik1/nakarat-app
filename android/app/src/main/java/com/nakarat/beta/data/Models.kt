package com.nakarat.beta.data

enum class AppLanguage(val tag: String) {
    TURKISH("tr"),
    ENGLISH("en");

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            if (tag.equals("en", ignoreCase = true)) ENGLISH else TURKISH
    }
}

enum class GameMode {
    FULL_SONGS,
    SHORT_PREVIEWS,
}

data class AppSettings(
    val language: AppLanguage = AppLanguage.TURKISH,
    val region: String = "TR",
    val onboardingComplete: Boolean = false,
    val demoMode: Boolean = false,
    val gameMode: GameMode = GameMode.FULL_SONGS,
    val spotifyClientId: String = DEFAULT_SPOTIFY_CLIENT_ID,
    val accessToken: String = "",
    val refreshToken: String = "",
    val tokenExpiryEpochMs: Long = 0L,
    val spotifyDisplayName: String = "",
) {
    val hasSpotifyClientId: Boolean get() = spotifyClientId.isNotBlank()
    val isSpotifyConnected: Boolean get() = accessToken.isNotBlank() || refreshToken.isNotBlank()
    val usesDemoPlayback: Boolean get() = demoMode || !isSpotifyConnected
}

data class PlaybackSnapshot(
    val isPlaying: Boolean,
    val progressMs: Long,
    val durationMs: Long,
)

sealed class ScanOutcome {
    data class TrackReady(val demo: Boolean) : ScanOutcome()
    data class Failed(val error: ScanError) : ScanOutcome()
}

enum class ScanError {
    UNREADABLE,
    SHORT_URL_FAILED,
    NO_DEVICE,
    SPOTIFY_PREMIUM,
    SPOTIFY_AUTH,
    PLAYBACK_FAILED,
    NEED_SPOTIFY,
    OFFLINE,
}

const val DEFAULT_SPOTIFY_CLIENT_ID = "98021b29181148ebb7035661c4ba0ccb"
const val SPOTIFY_REDIRECT_URI = "nakarat://callback"
const val SPOTIFY_SCOPES =
    "user-modify-playback-state user-read-playback-state user-read-currently-playing"
