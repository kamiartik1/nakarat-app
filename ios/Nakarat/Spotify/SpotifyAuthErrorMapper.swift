import Foundation

enum SpotifyAuthFailure: Equatable {
    case notAllowlisted
    case premiumRequired
    case spotifyMissing
    case generic
}

enum SpotifyAuthErrorMapper {
    /// Maps Spotify Auth / App Remote error strings to a user-facing case.
    /// Known SDK and OAuth values:
    /// - allowlist: access_denied, unauthorized_client, invalid_client,
    ///   "not registered", "development mode", "not authorized", "allowlist", "whitelist"
    /// - premium: strings containing "premium"
    /// - missing app: spotify_not_installed, AUTHENTICATION_SERVICE_UNAVAILABLE, "not installed"
    /// - generic fallback: User cancelled, LoginActivity being finished, Unknown error,
    ///   NO_CALLER_ERROR, NO_REQUEST_ERROR, Missing INTERNET permission,
    ///   server_error, temporarily_unavailable, invalid_scope
    static func classify(_ raw: String?, spotifyInstalled: Bool = true) -> SpotifyAuthFailure {
        if !spotifyInstalled { return .spotifyMissing }
        let value = raw?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if value.isEmpty { return .generic }
        let lower = value.lowercased()
        if lower.contains("spotify_not_installed")
            || lower.contains("authentication_service_unavailable")
            || lower.contains("not installed")
            || lower.contains("spotify app is not") {
            return .spotifyMissing
        }
        if lower.contains("premium") {
            return .premiumRequired
        }
        if lower == "access_denied"
            || lower.contains("access_denied")
            || lower.contains("unauthorized_client")
            || lower.contains("invalid_client")
            || lower.contains("not registered")
            || lower.contains("not been registered")
            || lower.contains("development mode")
            || lower.contains("not authorized")
            || lower.contains("allowlist")
            || lower.contains("whitelist")
            || lower.contains("user not found") {
            return .notAllowlisted
        }
        return .generic
    }
}
