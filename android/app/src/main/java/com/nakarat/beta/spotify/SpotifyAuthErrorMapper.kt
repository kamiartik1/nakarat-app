package com.nakarat.beta.spotify

enum class SpotifyAuthFailure {
    NOT_ALLOWLISTED,
    PREMIUM_REQUIRED,
    SPOTIFY_MISSING,
    GENERIC,
}

/**
 * Maps Spotify Auth / App Remote error strings to a user-facing case.
 * Known SDK and OAuth values:
 * - allowlist: access_denied, unauthorized_client, invalid_client,
 *   "not registered", "development mode", "not authorized", "allowlist", "whitelist"
 * - premium: strings containing "premium"
 * - missing app: AUTHENTICATION_SERVICE_UNAVAILABLE, "not installed"
 * - generic fallback: User cancelled, LoginActivity being finished, Unknown error,
 *   NO_CALLER_ERROR, NO_REQUEST_ERROR, Missing INTERNET permission,
 *   server_error, temporarily_unavailable, invalid_scope
 */
object SpotifyAuthErrorMapper {
    fun classify(raw: String?, spotifyInstalled: Boolean = true): SpotifyAuthFailure {
        if (!spotifyInstalled) return SpotifyAuthFailure.SPOTIFY_MISSING
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return SpotifyAuthFailure.GENERIC
        val lower = value.lowercase()
        if (lower.contains("authentication_service_unavailable") ||
            lower.contains("not installed") ||
            lower.contains("spotify app is not")
        ) {
            return SpotifyAuthFailure.SPOTIFY_MISSING
        }
        if (lower.contains("premium")) {
            return SpotifyAuthFailure.PREMIUM_REQUIRED
        }
        if (lower == "access_denied" ||
            lower.contains("access_denied") ||
            lower.contains("unauthorized_client") ||
            lower.contains("invalid_client") ||
            lower.contains("not registered") ||
            lower.contains("not been registered") ||
            lower.contains("development mode") ||
            lower.contains("not authorized") ||
            lower.contains("allowlist") ||
            lower.contains("whitelist") ||
            lower.contains("user not found")
        ) {
            return SpotifyAuthFailure.NOT_ALLOWLISTED
        }
        return SpotifyAuthFailure.GENERIC
    }
}
