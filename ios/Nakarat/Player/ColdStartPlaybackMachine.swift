import Foundation

/// Explicit scan-to-play phases. Android can mirror these transitions.
enum PlaybackPhase: Equatable {
    case idle
    case probingConnection
    case wakingSpotify
    case waitingForSpotifyReturn
    case reconnecting
    case issuingPlay
    case confirmingPlayback
    case playing
    case failed
}

enum PlaybackEvent: Equatable {
    case scan(connected: Bool, hasToken: Bool)
    case connectSucceeded
    case connectFailed
    case wakeAccepted
    case wakeRejected
    case spotifyReturned
    case requestedTrackPlaying
    case requestedTrackNotReady
    case playCallbackFailed
    case retriesExhausted
}

enum ColdStartPlaybackMachine {
    /// Cold start means Spotify is not reachable over App Remote.
    /// A stored token is not enough: `connect()` cannot wake a killed Spotify.
    /// The scanned track URI must be passed to `authorizeAndPlayURI`.
    static func reduce(_ phase: PlaybackPhase, _ event: PlaybackEvent) -> PlaybackPhase {
        switch (phase, event) {
        case (.idle, .scan(connected: true, hasToken: _)):
            return .issuingPlay
        case (.idle, .scan(connected: false, hasToken: true)):
            return .probingConnection
        case (.idle, .scan(connected: false, hasToken: false)):
            return .wakingSpotify

        case (.probingConnection, .connectSucceeded):
            return .issuingPlay
        case (.probingConnection, .connectFailed):
            return .wakingSpotify

        case (.wakingSpotify, .wakeAccepted):
            return .waitingForSpotifyReturn
        case (.wakingSpotify, .wakeRejected):
            return .failed

        case (.waitingForSpotifyReturn, .spotifyReturned):
            return .reconnecting
        case (.waitingForSpotifyReturn, .connectSucceeded):
            return .confirmingPlayback
        case (.waitingForSpotifyReturn, .requestedTrackPlaying):
            return .playing
        case (.reconnecting, .requestedTrackPlaying):
            return .playing

        case (.reconnecting, .connectSucceeded):
            return .confirmingPlayback
        case (.reconnecting, .connectFailed):
            return .reconnecting
        case (.reconnecting, .retriesExhausted):
            return .failed

        case (.issuingPlay, .requestedTrackPlaying):
            return .playing
        case (.issuingPlay, .playCallbackFailed):
            return .confirmingPlayback
        case (.issuingPlay, .requestedTrackNotReady):
            return .confirmingPlayback

        case (.confirmingPlayback, .requestedTrackPlaying):
            return .playing
        case (.confirmingPlayback, .requestedTrackNotReady):
            return .issuingPlay
        case (.confirmingPlayback, .retriesExhausted):
            return .failed

        case (.playing, .scan(connected: true, hasToken: _)):
            return .issuingPlay
        case (.playing, .scan(connected: false, hasToken: _)):
            return .probingConnection

        default:
            return phase
        }
    }

    /// The error banner is allowed only after the machine has given up.
    /// Starting, returning, reconnecting, and confirming are not failures.
    static func mayShowPlaybackError(_ phase: PlaybackPhase) -> Bool {
        phase == .failed
    }
}
