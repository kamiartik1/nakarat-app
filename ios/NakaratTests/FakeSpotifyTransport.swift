import Foundation
@testable import Nakarat

/// In-memory Spotify used by the scan-to-play simulation tests.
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
    var wakeStartsRequestedTrack = true

    private(set) var authorizeURIs: [String] = []
    private(set) var playURIs: [String] = []
    private(set) var connectCount = 0
    private(set) var currentURI: String?
    private(set) var isPaused = true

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
        onConnected?()
        publishState()
    }

    func disconnect() {
        isConnected = false
        onDisconnected?()
    }

    func authorizeAndPlayURI(_ uri: String) async -> Bool {
        authorizeURIs.append(uri)
        guard isInstalled else { return false }
        isKilled = false
        if accessToken == nil {
            accessToken = "fake-token"
        }
        if wakeStartsRequestedTrack {
            currentURI = uri
            isPaused = false
        }
        publishState()
        return true
    }

    func play(uri: String) async -> Error? {
        playURIs.append(uri)
        currentURI = uri
        isPaused = false
        publishState()
        if playCallbackFails {
            return NSError(domain: "fake.spotify", code: -2001, userInfo: [
                NSLocalizedDescriptionKey: "End of stream.",
            ])
        }
        return nil
    }

    func pause() async {
        isPaused = true
        publishState()
    }

    func resume() async throws {
        isPaused = false
        publishState()
    }

    func seekToStart() async throws {}

    func fetchPlayerState() async -> PlaybackObservation? {
        observation()
    }

    func subscribeToPlayerState() {
        publishState()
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

    func observation() -> PlaybackObservation? {
        guard let currentURI else { return nil }
        return PlaybackObservation(
            trackURI: currentURI,
            isPaused: isPaused,
            positionMs: isPaused ? 0 : 1500,
            durationMs: 208_000
        )
    }

    private func publishState() {
        guard let observation = observation() else { return }
        onPlayerState?(observation)
    }
}
