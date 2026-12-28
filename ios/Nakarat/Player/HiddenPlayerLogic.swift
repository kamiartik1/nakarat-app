import Foundation

enum GameMode: String, Codable, Equatable {
    case full
    case preview
}

struct HiddenPlaybackSnapshot: Equatable {
    var isPlaying: Bool
    var progressMs: Int
    var durationMs: Int

    static let idle = HiddenPlaybackSnapshot(isPlaying: false, progressMs: 0, durationMs: 0)
}

enum HiddenPlayerLogic {
    static let previewLimitMs = 30_000
    static let demoDurationMs = 208_000

    /// Hidden mode keeps only transport state. Title, artist, album, and year are dropped.
    static func snapshot(isPaused: Bool, positionMs: Int, durationMs: Int) -> HiddenPlaybackSnapshot {
        HiddenPlaybackSnapshot(
            isPlaying: !isPaused,
            progressMs: max(0, positionMs),
            durationMs: max(0, durationMs)
        )
    }

    static func visibleMetadata(title: String?, artist: String?, album: String?, year: String?) -> [String] {
        _ = (title, artist, album, year)
        return []
    }

    static func progressFraction(_ snapshot: HiddenPlaybackSnapshot) -> Double {
        guard snapshot.durationMs > 0 else { return 0.08 }
        return min(1, Double(snapshot.progressMs) / Double(snapshot.durationMs))
    }

    static func formatTime(_ ms: Int) -> String {
        let total = max(0, ms / 1000)
        let minutes = total / 60
        let seconds = total % 60
        return String(format: "%d:%02d", minutes, seconds)
    }

    static func shouldStopPreview(elapsedMs: Int, mode: GameMode) -> Bool {
        mode == .preview && elapsedMs >= previewLimitMs
    }

    static func tickDemo(progressMs: Int, durationMs: Int, stepMs: Int = 500) -> Int {
        min(durationMs > 0 ? durationMs : demoDurationMs, progressMs + stepMs)
    }

    /// Spotify reports position only on state changes. Advance locally from the last anchor.
    static func interpolatedProgress(
        anchorMs: Int,
        elapsedMs: Int,
        isPlaying: Bool,
        durationMs: Int
    ) -> Int {
        let base = max(0, anchorMs)
        guard isPlaying else { return base }
        let advanced = base + max(0, elapsedMs)
        guard durationMs > 0 else { return advanced }
        return min(durationMs, advanced)
    }

    static func statusLabel(isPlaying: Bool, playing: String, paused: String) -> String {
        isPlaying ? playing : paused
    }
}

enum VinylSpin {
    static let revolutionSeconds = 3.2
    static let scanSuccessNanoseconds: UInt64 = 350_000_000

    /// Degrees clockwise. Paused playback holds the last angle.
    static func angle(base: Double, spinning: Bool, elapsedSeconds: Double) -> Double {
        guard spinning else { return base.truncatingRemainder(dividingBy: 360) }
        let advanced = base + max(0, elapsedSeconds) * (360 / revolutionSeconds)
        let wrapped = advanced.truncatingRemainder(dividingBy: 360)
        return wrapped < 0 ? wrapped + 360 : wrapped
    }
}

enum PlaybackStartPlan: Equatable {
    case playOnRemote
    case reconnectThenPlay
    case wakeSpotifyAndPlay
}

enum SpotifyPlayPlanner {
    /// Choose the quietest path that can still start audio after a scan.
    static func plan(isRemoteConnected: Bool, hasAccessToken: Bool) -> PlaybackStartPlan {
        if isRemoteConnected {
            return .playOnRemote
        }
        if hasAccessToken {
            return .reconnectThenPlay
        }
        return .wakeSpotifyAndPlay
    }
}
