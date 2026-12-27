import Foundation

/// Observed Spotify transport. The URI is used only to confirm the scanned card.
/// Title, artist, album, and artwork are never copied into the UI.
struct PlaybackObservation: Equatable {
    var trackURI: String
    var isPaused: Bool
    var positionMs: Int
    var durationMs: Int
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

    /// Playback counts as started when Spotify is not paused and the current track is the
    /// scanned URI, or the first new track that started after our play call (a relink).
    /// A later skip or autoplay URI is not accepted. The previous track still playing is not success.
    static func playbackStarted(
        requestedURI: String,
        observation: PlaybackObservation?,
        trackURIBeforePlay: String?,
        acceptedRelinkURI: String? = nil
    ) -> Bool {
        guard let observation, !observation.isPaused else { return false }
        if confirm(requestedURI: requestedURI, observation: observation) == .requestedTrackPlaying {
            return true
        }
        let observed = observation.trackURI.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !observed.isEmpty else { return false }
        if let accepted = acceptedRelinkURI?.trimmingCharacters(in: .whitespacesAndNewlines), !accepted.isEmpty {
            return trackID(from: observed) == trackID(from: accepted) || observed == accepted
        }
        let before = trackURIBeforePlay?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if before.isEmpty { return true }
        return observed != before && trackID(from: observed) != trackID(from: before)
    }

    /// Position and duration may be applied only for the requested track or the accepted relink.
    static func isAcceptedTrack(
        requestedURI: String,
        observation: PlaybackObservation,
        trackURIBeforePlay: String?,
        acceptedRelinkURI: String?,
        alreadyConfirmed: Bool
    ) -> Bool {
        if confirm(requestedURI: requestedURI, observation: observation) != .differentTrack,
           confirm(requestedURI: requestedURI, observation: observation) != .unknown {
            return true
        }
        let observed = observation.trackURI.trimmingCharacters(in: .whitespacesAndNewlines)
        if let accepted = acceptedRelinkURI?.trimmingCharacters(in: .whitespacesAndNewlines), !accepted.isEmpty {
            return trackID(from: observed) == trackID(from: accepted) || observed == accepted
        }
        if alreadyConfirmed { return false }
        let before = trackURIBeforePlay?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if observed.isEmpty { return false }
        if before.isEmpty { return true }
        return observed != before && trackID(from: observed) != trackID(from: before)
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
