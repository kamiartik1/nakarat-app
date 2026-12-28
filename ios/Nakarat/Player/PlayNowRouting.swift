import Foundation

enum PlayNowRoute: Equatable {
    case player
    case scanner
}

/// Live Spotify transport used only to decide where Şimdi Oyna goes.
/// Title, artist, album, and year are never part of this reading.
struct LivePlaybackReading: Equatable {
    var connected: Bool
    var trackURI: String
    var isPaused: Bool
    var positionMs: Int
    var durationMs: Int

    static let disconnected = LivePlaybackReading(
        connected: false,
        trackURI: "",
        isPaused: true,
        positionMs: 0,
        durationMs: 0
    )
}

enum PlayNowRouting {
    /// A track is loaded when App Remote is connected and Spotify still has that
    /// track short of its end, whether it is playing or paused.
    static func route(_ reading: LivePlaybackReading) -> PlayNowRoute {
        guard reading.connected else { return .scanner }
        let uri = reading.trackURI.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !uri.isEmpty else { return .scanner }
        if reading.durationMs > 0, reading.positionMs >= reading.durationMs {
            return .scanner
        }
        return .player
    }

    static func reason(_ reading: LivePlaybackReading) -> String {
        if !reading.connected { return "disconnected" }
        if reading.trackURI.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return "no track" }
        if reading.durationMs > 0, reading.positionMs >= reading.durationMs { return "finished" }
        return reading.isPaused ? "paused" : "playing"
    }

    static func logLine(_ reading: LivePlaybackReading) -> String {
        let route = route(reading) == .player ? "player" : "scanner"
        return "play now route=\(route) reason=\(reason(reading)) connected=\(reading.connected) paused=\(reading.isPaused) pos=\(reading.positionMs) dur=\(reading.durationMs)"
    }
}
