import Foundation

/// Observed Spotify transport. The URI is used only to confirm the scanned card.
/// Title, artist, album, and artwork are never copied into the UI.
struct PlaybackObservation: Equatable {
    var trackURI: String
    var isPaused: Bool
    var positionMs: Int
    var durationMs: Int
    /// When this sample was taken. Progress between samples advances from this timestamp.
    var sampledAtMs: Int = 0
}

enum PlaybackConfirmation: Equatable {
    case requestedTrackPlaying
    case requestedTrackPaused
    case differentTrack
    case unknown
}

enum PlaybackAttemptDecision: Equatable {
    case succeeded
    case retry
    case failed
}

enum PlaybackReconciler {
    static let maxAttempts = 3

    /// Accept either `spotify:track:<id>` or a bare track id.
    static func trackID(from raw: String?) -> String? {
        guard let raw else { return nil }
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return nil }
        if let range = value.range(of: "spotify:track:") {
            let id = String(value[range.upperBound...]).split(separator: "?").first.map(String.init) ?? ""
            return id.isEmpty ? nil : id
        }
        if value.range(of: "^[A-Za-z0-9]{22}$", options: .regularExpression) != nil {
            return value
        }
        return nil
    }

    static func confirm(requestedURI: String, observation: PlaybackObservation?) -> PlaybackConfirmation {
        guard let observation, let requested = trackID(from: requestedURI), let observed = trackID(from: observation.trackURI) else {
            return .unknown
        }
        guard requested == observed else { return .differentTrack }
        return observation.isPaused ? .requestedTrackPaused : .requestedTrackPlaying
    }

    /// Playback counts as started only when Spotify is playing the scanned card's track.
    /// A callback for the previous track, or any other URI, is not success.
    static func playbackStarted(
        requestedURI: String,
        observation: PlaybackObservation?,
        trackURIBeforePlay: String?,
        acceptedRelinkURI: String? = nil
    ) -> Bool {
        _ = (trackURIBeforePlay, acceptedRelinkURI)
        guard let observation, !observation.isPaused else { return false }
        return confirm(requestedURI: requestedURI, observation: observation) == .requestedTrackPlaying
    }

    /// Position and duration may be applied only for the scanned card's track.
    static func isAcceptedTrack(
        requestedURI: String,
        observation: PlaybackObservation,
        trackURIBeforePlay: String?,
        acceptedRelinkURI: String?,
        alreadyConfirmed: Bool
    ) -> Bool {
        _ = (trackURIBeforePlay, acceptedRelinkURI, alreadyConfirmed)
        let confirmation = confirm(requestedURI: requestedURI, observation: observation)
        return confirmation == .requestedTrackPlaying || confirmation == .requestedTrackPaused
    }

    static func sameTrack(_ lhs: String?, _ rhs: String?) -> Bool {
        guard let left = trackID(from: lhs), let right = trackID(from: rhs) else { return false }
        return left == right
    }

    /// Advance a Spotify sample from its own timestamp. Never invent a reset to zero.
    /// A sample taken while paused is never extrapolated, including the first playing
    /// sample after resume: that position is the resume anchor.
    static func livePositionMs(_ observation: PlaybackObservation, nowMs: Int) -> Int {
        displayPositionMs(observation, previousPaused: false, nowMs: nowMs)
    }

    static func displayPositionMs(
        _ observation: PlaybackObservation,
        previousPaused: Bool,
        nowMs: Int
    ) -> Int {
        let base = max(0, observation.positionMs)
        if observation.isPaused || previousPaused { return base }
        guard observation.sampledAtMs > 0 else { return base }
        let elapsed = max(0, nowMs - observation.sampledAtMs)
        let advanced = base + elapsed
        guard observation.durationMs > 0 else { return advanced }
        return min(observation.durationMs, advanced)
    }

    /// A play callback error is not a failure when Spotify is already playing the scanned track.
    /// The App Remote callback can report a dropped connection after playback has started.
    static func decide(
        confirmation: PlaybackConfirmation,
        callbackFailed: Bool,
        attempt: Int,
        maxAttempts: Int = maxAttempts
    ) -> PlaybackAttemptDecision {
        if confirmation == .requestedTrackPlaying {
            return .succeeded
        }
        if attempt < maxAttempts {
            return .retry
        }
        // Last attempt: a successful callback with no contradictory state is enough
        // only when we never saw another track. A failed callback still needs proof.
        if !callbackFailed && confirmation != .differentTrack {
            return .succeeded
        }
        return .failed
    }

    static func shouldShowPlaybackError(_ decision: PlaybackAttemptDecision) -> Bool {
        decision == .failed
    }
}
