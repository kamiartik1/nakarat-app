import Foundation

enum ParsedQr: Equatable {
    case spotify(trackId: String)
    case shortLink(url: String)
    case unknown(raw: String)
}

enum QrTrackParser {
    private static let trackIdPattern = "^[A-Za-z0-9]{16,32}$"
    private static let spotifyHosts: Set<String> = [
        "open.spotify.com",
        "www.open.spotify.com",
        "play.spotify.com",
        "spotify.com",
        "www.spotify.com",
    ]
    private static let shortHosts: Set<String> = [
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
        return findEmbeddedTrackId(value)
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
        if let id = parseTrackId(resolved) { return id }
        return parseTrackId(location)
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
        let marker = "spotify:track:"
        guard let range = value.range(of: marker, options: .caseInsensitive) else { return nil }
        let rest = String(value[range.upperBound...])
        let id = rest.split(whereSeparator: { $0 == "?" || $0 == "#" || $0 == "/" || $0 == "&" }).first.map(String.init) ?? rest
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
        guard let trackIndex = segments.firstIndex(where: { $0.lowercased() == "track" }),
              trackIndex + 1 < segments.count
        else { return nil }
        let id = segments[trackIndex + 1].split(separator: "?").first.map(String.init) ?? segments[trackIndex + 1]
        return isTrackId(id) ? id : nil
    }

    private static func findEmbeddedTrackId(_ value: String) -> String? {
        let uri = try? NSRegularExpression(pattern: "spotify:track:([A-Za-z0-9]{16,32})", options: .caseInsensitive)
        if let match = uri?.firstMatch(in: value, range: NSRange(value.startIndex..., in: value)),
           let range = Range(match.range(at: 1), in: value) {
            return String(value[range])
        }
        let link = try? NSRegularExpression(
            pattern: "https?://(?:open|play)\\.spotify\\.com/(?:intl-[A-Za-z]{2}/)?track/([A-Za-z0-9]{16,32})",
            options: .caseInsensitive
        )
        if let match = link?.firstMatch(in: value, range: NSRange(value.startIndex..., in: value)),
           let range = Range(match.range(at: 1), in: value) {
            return String(value[range])
        }
        return nil
    }

    private static func isTrackId(_ value: String) -> Bool {
        value.range(of: trackIdPattern, options: .regularExpression) != nil
    }
}
