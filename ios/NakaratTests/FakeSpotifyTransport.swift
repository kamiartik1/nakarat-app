import Foundation
@testable import Nakarat

/// In-memory Spotify used by the scan-to-play simulation tests.
/// Position advances while playing, freezes on pause, and resets when a new track starts.
@MainActor
final class FakeSpotifyTransport: SpotifyTransport {
    var isConnected = false
    var accessToken: String?

    var onConnected: (() -> Void)?
    var onConnectFailed: (() -> Void)?
    var onDisconnected: (() -> Void)?
    var onPlayerState: ((PlaybackObservation) -> Void)?

    /// Killed Spotify cannot accept App Remote connections until it is woken.
    var isKilled = false
    var isInstalled = true
    /// Connect attempts that fail even while Spotify is running.
    var connectFailuresRemaining = 0
    /// Play callback reports an error even though the track starts.
    var playCallbackFails = false
    /// Hold the play callback until the caller times out.
    var playCallbackHangs = false
    /// Hold the play callback so a failure can arrive after player state already confirmed playback.
    var playCallbackDelayNanoseconds: UInt64 = 0
    /// Delay before the fake actually starts the requested track.
    var playStartDelayNanoseconds: UInt64 = 0
    /// Delay before a player-state event is delivered.
    var statePublishDelayNanoseconds: UInt64 = 0
    /// Deliver each player-state event twice.
    var duplicatePlayerState = false
    var wakeStartsRequestedTrack = true
    /// Play callback succeeds but Spotify stays on the previous track.
    var dropPlayCalls = false
    /// Hold player state back so playback can succeed before duration arrives.
    var suppressPlayerState = false
    /// Spotify market relinking: player state reports this URI instead of the one that was played.
    var reportedURIOverride: String?
    /// First player-state sample after play still describes the previous track.
    var emitPreviousTrackFirst = false
    /// Report paused for this long after play starts, then resume the playing state.
    var pausedAfterPlayNanoseconds: UInt64 = 0
    /// Report duration 0 until this delay has passed.
    var durationDelayNanoseconds: UInt64 = 0
    /// Never report a duration.
    var hideDuration = false
    /// When set, fetch and events report this observation instead of the live one.
    var forcedObservation: PlaybackObservation?
    /// Successful connects that look connected but never deliver player state, and whose play/resume calls fail.
    var deadConnectionsRemaining = 0
    private(set) var connectionIsDead = false
    private(set) var disconnectCount = 0
    private(set) var playCallbackFinished = false
    private(set) var subscribeCount = 0
    private var subscribed = false

    private(set) var authorizeURIs: [String] = []
    private(set) var playURIs: [String] = []
    private(set) var pauseCount = 0
    private(set) var resumeCount = 0
    private(set) var connectCount = 0
    private(set) var currentURI: String?
    private(set) var previousURI: String?
    private(set) var isPaused = true
    var durationMs = 208_000
    private var playStartedAt = Date()

    private var positionAnchorMs = 0
    private var positionAnchorAt = Date()

    func connect() {
        connectCount += 1
        if isKilled {
            isConnected = false
            onConnectFailed?()
            return
        }
        if connectFailuresRemaining > 0 {
            connectFailuresRemaining -= 1
            isConnected = false
            onConnectFailed?()
            return
        }
        isConnected = true
        subscribed = false
        if deadConnectionsRemaining > 0 {
            deadConnectionsRemaining -= 1
            connectionIsDead = true
        } else {
            connectionIsDead = false
        }
        onConnected?()
        if !connectionIsDead {
            publishState()
        }
    }

    func disconnect() {
        disconnectCount += 1
        freezePosition()
        isConnected = false
        subscribed = false
        connectionIsDead = false
        onDisconnected?()
    }

    /// Mark the current socket dead without dropping `isConnected`, matching a half-open App Remote session.
    func markConnectionDead() {
        connectionIsDead = true
    }

    func authorizeAndPlayURI(_ uri: String) async -> Bool {
        authorizeURIs.append(uri)
        guard isInstalled else { return false }
        isKilled = false
        if accessToken == nil {
            accessToken = "fake-token"
        }
        if wakeStartsRequestedTrack {
            startTrack(uri)
        }
        if !withholdsPlayerState {
            publishState()
        }
        return true
    }

    func play(uri: String) async -> Error? {
        playURIs.append(uri)
        playCallbackFinished = false
        if connectionIsDead {
            playCallbackFinished = true
            return NSError(domain: "fake.spotify", code: -2000, userInfo: [
                NSLocalizedDescriptionKey: "The request failed.",
            ])
        }
        if playStartDelayNanoseconds > 0 {
            try? await Task.sleep(nanoseconds: playStartDelayNanoseconds)
        }
        previousURI = currentURI
        if dropPlayCalls { return nil }
        startTrack(uri)
        if emitPreviousTrackFirst, let previousURI {
            deliver(PlaybackObservation(
                trackURI: previousURI,
                isPaused: false,
                positionMs: 12_000,
                durationMs: durationMs
            ))
        }
        if pausedAfterPlayNanoseconds > 0 {
            isPaused = true
            publishState()
            let delay = pausedAfterPlayNanoseconds
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: delay)
                self.isPaused = false
                self.publishState()
            }
        } else {
            publishState()
        }
        if durationDelayNanoseconds > 0 {
            let delay = durationDelayNanoseconds
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: delay)
                self.publishState()
            }
        }
        if playCallbackHangs {
            try? await Task.sleep(nanoseconds: 30_000_000_000)
        }
        if playCallbackDelayNanoseconds > 0 {
            try? await Task.sleep(nanoseconds: playCallbackDelayNanoseconds)
        }
        playCallbackFinished = true
        if playCallbackFails {
            return NSError(domain: "fake.spotify", code: -2001, userInfo: [
                NSLocalizedDescriptionKey: "End of stream.",
            ])
        }
        return nil
    }

    func republishPlayerState() {
        publishState()
    }

    /// Push an arbitrary player-state sample, including a stale or out-of-order one.
    func emit(_ observation: PlaybackObservation) {
        deliver(observation)
    }

    func pause() async {
        pauseCount += 1
        freezePosition()
        isPaused = true
        publishState()
    }

    func resume() async throws {
        resumeCount += 1
        if connectionIsDead {
            throw NSError(domain: "fake.spotify", code: -2000, userInfo: [
                NSLocalizedDescriptionKey: "The request failed.",
            ])
        }
        isPaused = false
        positionAnchorAt = Date()
        publishState()
    }

    func seekToStart() async throws {
        if connectionIsDead {
            throw NSError(domain: "fake.spotify", code: -2000, userInfo: [
                NSLocalizedDescriptionKey: "The request failed.",
            ])
        }
        positionAnchorMs = 0
        positionAnchorAt = Date()
        publishState()
    }

    func fetchPlayerState() async -> PlaybackObservation? {
        observation()
    }

    func subscribeToPlayerState() {
        guard !subscribed else { return }
        subscribed = true
        subscribeCount += 1
        if !connectionIsDead {
            publishState()
        }
    }

    func accessToken(from url: URL) -> String? {
        URLComponents(url: url, resolvingAgainstBaseURL: false)?
            .queryItems?
            .first(where: { $0.name == "access_token" })?
            .value
    }

    func authorizationFailed(from url: URL) -> Bool {
        url.absoluteString.contains("error=")
    }

    /// Dead or not-yet-connected cold wake must not leak player state, matching the real-device log.
    private var withholdsPlayerState: Bool {
        connectionIsDead || (deadConnectionsRemaining > 0 && !isConnected)
    }

    func observation() -> PlaybackObservation? {
        if withholdsPlayerState { return nil }
        if let forcedObservation { return forcedObservation }
        guard !suppressPlayerState, let currentURI else { return nil }
        let elapsed = Date().timeIntervalSince(playStartedAt) * 1_000_000_000
        let durationReady = !hideDuration && (durationDelayNanoseconds == 0 || elapsed >= Double(durationDelayNanoseconds))
        return PlaybackObservation(
            trackURI: reportedURIOverride ?? currentURI,
            isPaused: isPaused,
            positionMs: currentPosition(),
            durationMs: durationReady ? durationMs : 0
        )
    }

    func finishTrack() {
        positionAnchorMs = durationMs
        isPaused = true
        publishState()
    }

    /// Place the fake song at a known position, as if it had already been playing.
    func jumpPlayback(toMs positionMs: Int) {
        positionAnchorMs = max(0, positionMs)
        positionAnchorAt = Date()
        publishState()
    }

    func currentPosition() -> Int {
        if isPaused { return max(0, positionAnchorMs) }
        let elapsed = Int(Date().timeIntervalSince(positionAnchorAt) * 1000)
        return min(durationMs, max(0, positionAnchorMs + elapsed))
    }

    private func startTrack(_ uri: String) {
        positionAnchorMs = 0
        currentURI = uri
        isPaused = false
        positionAnchorAt = Date()
        playStartedAt = Date()
    }

    private func freezePosition() {
        positionAnchorMs = currentPosition()
    }

    private func publishState() {
        guard !withholdsPlayerState, let observation = observation() else { return }
        deliver(observation)
    }

    private func deliver(_ observation: PlaybackObservation) {
        let copies = duplicatePlayerState ? 2 : 1
        if statePublishDelayNanoseconds == 0 {
            for _ in 0..<copies {
                onPlayerState?(observation)
            }
            return
        }
        let delay = statePublishDelayNanoseconds
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: delay)
            for _ in 0..<copies {
                self.onPlayerState?(observation)
            }
        }
    }
}
