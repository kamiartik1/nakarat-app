import Foundation

enum ParsedQr: Equatable {
    case spotify(trackId: String)
    case shortLink(url: String)
    case unknown(raw: String)
}

enum QrTrackParser {
    private static let trackIdPattern = "^[A-Za-z0-9]{22}$"
    static let spotifyHosts: Set<String> = [
        "open.spotify.com",
        "www.open.spotify.com",
        "play.spotify.com",
        "spotify.com",
        "www.spotify.com",
    ]
    static let shortHosts: Set<String> = [
        "nakarat.s.gy",
        "www.nakarat.s.gy",
        "spotify.link",
        "www.spotify.link",
        "spotify.app.link",
    ]

    static func parseTrackId(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return nil }
        if let id = parseSpotifyURI(value) { return id }
        if let id = parseSpotifyURL(value) { return id }
        return nil
    }

    static func isShortLink(_ raw: String?) -> Bool {
        guard let raw else { return false }
        guard let url = URL(string: raw.trimmingCharacters(in: .whitespacesAndNewlines)),
              let scheme = url.scheme?.lowercased(),
              let host = url.host?.lowercased()
        else { return false }
        let path = url.path
        return (scheme == "http" || scheme == "https")
            && shortHosts.contains(host)
            && !path.isEmpty
            && path != "/"
    }

    static func isSpotifyHost(_ raw: String?) -> Bool {
        guard let raw,
              let url = URL(string: raw.trimmingCharacters(in: .whitespacesAndNewlines)),
              let scheme = url.scheme?.lowercased(),
              let host = url.host?.lowercased()
        else { return false }
        return (scheme == "http" || scheme == "https") && spotifyHosts.contains(host)
    }

    /// After a short-link hop, only another short link or a Spotify host may be followed.
    static func isAllowedRedirect(_ raw: String?, extraHosts: Set<String> = []) -> Bool {
        guard let raw else { return false }
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if parseTrackId(value) != nil || isShortLink(value) || isSpotifyHost(value) {
            return true
        }
        guard let url = URL(string: value),
              let scheme = url.scheme?.lowercased(),
              let host = url.host?.lowercased()
        else { return false }
        return (scheme == "http" || scheme == "https") && extraHosts.contains(host)
    }

    static func parsePayload(_ raw: String) -> ParsedQr {
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if let trackId = parseTrackId(value) {
            return .spotify(trackId: trackId)
        }
        if isShortLink(value), let url = URL(string: value) {
            return .shortLink(url: url.absoluteString)
        }
        return .unknown(raw: value)
    }

    static func extractTrackId(fromRedirect location: String?, baseURL: String? = nil) -> String? {
        guard let location, !location.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return nil
        }
        let resolved = resolveAgainst(baseURL: baseURL, location: location)
        return parseTrackId(resolved)
    }

    static func resolveAgainst(baseURL: String?, location: String) -> String {
        let trimmed = location.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.hasPrefix("http://") || trimmed.hasPrefix("https://") || trimmed.hasPrefix("spotify:") {
            return trimmed
        }
        guard let baseURL, let base = URL(string: baseURL) else { return trimmed }
        return URL(string: trimmed, relativeTo: base)?.absoluteString ?? trimmed
    }

    private static func parseSpotifyURI(_ value: String) -> String? {
        let prefix = "spotify:track:"
        guard value.lowercased().hasPrefix(prefix) else { return nil }
        let rest = String(value.dropFirst(prefix.count))
        let id = rest.split(whereSeparator: { $0 == "?" || $0 == "#" }).first.map(String.init) ?? rest
        guard !id.contains("/"), !id.contains("&") else { return nil }
        return isTrackId(id) ? id : nil
    }

    private static func parseSpotifyURL(_ value: String) -> String? {
        guard let url = URL(string: value),
              let scheme = url.scheme?.lowercased(),
              scheme == "http" || scheme == "https",
              let host = url.host?.lowercased(),
              spotifyHosts.contains(host)
        else { return nil }
        let segments = url.path.split(separator: "/").map(String.init)
        let trackIndex: Int
        if segments.count >= 2, segments[0].lowercased() == "track" {
            trackIndex = 0
        } else if segments.count >= 3,
                  segments[0].lowercased().range(of: "^intl-[a-z]{2}$", options: .regularExpression) != nil,
                  segments[1].lowercased() == "track" {
            trackIndex = 1
        } else {
            return nil
        }
        guard trackIndex + 1 < segments.count else { return nil }
        let id = segments[trackIndex + 1]
        return isTrackId(id) ? id : nil
    }

    private static func isTrackId(_ value: String) -> Bool {
        value.range(of: trackIdPattern, options: .regularExpression) != nil
    }
}
