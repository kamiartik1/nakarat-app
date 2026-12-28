import Foundation
import SpotifyiOS

/// App Remote and the wake-Spotify call, isolated so tests can drive a fake Spotify.
protocol SpotifyTransport: AnyObject {
    var isConnected: Bool { get }
    var accessToken: String? { get set }

    var onConnected: (() -> Void)? { get set }
    var onConnectFailed: (() -> Void)? { get set }
    var onDisconnected: (() -> Void)? { get set }
    var onPlayerState: ((PlaybackObservation) -> Void)? { get set }

    func connect()
    func disconnect()
    /// Wakes Spotify if needed and asks it to play `uri`. Returns false when Spotify is not installed.
    func authorizeAndPlayURI(_ uri: String) async -> Bool
    /// Returns a callback error, if the App Remote play call reported one.
    func play(uri: String) async -> Error?
    func pause() async
    func resume() async throws
    func seekToStart() async throws
    func fetchPlayerState() async -> PlaybackObservation?
    func subscribeToPlayerState()
    func accessToken(from url: URL) -> String?
    func authorizationFailed(from url: URL) -> Bool
}

/// Live Spotify iOS SDK transport.
final class SpotifyAppRemoteTransport: NSObject, SpotifyTransport {
    private let appRemote: SPTAppRemote
    private(set) var lastConnectError: String?

    var onConnected: (() -> Void)?
    var onConnectFailed: (() -> Void)?
    var onDisconnected: (() -> Void)?
    var onPlayerState: ((PlaybackObservation) -> Void)?

    var isConnected: Bool { appRemote.isConnected }

    var accessToken: String? {
        get { appRemote.connectionParameters.accessToken }
        set { appRemote.connectionParameters.accessToken = newValue }
    }

    init(appRemote: SPTAppRemote) {
        self.appRemote = appRemote
        super.init()
        appRemote.delegate = self
    }

    func connect() {
        appRemote.connect()
    }

    func disconnect() {
        subscribedToPlayerState = false
        subscribeAttempts = 0
        appRemote.disconnect()
    }

    func authorizeAndPlayURI(_ uri: String) async -> Bool {
        await withCheckedContinuation { continuation in
            appRemote.authorizeAndPlayURI(uri) { installed in
                continuation.resume(returning: installed)
            }
        }
    }

    func play(uri: String) async -> Error? {
        guard let playerAPI = appRemote.playerAPI else {
            recordDiagnostic("play playerAPI nil connected=\(appRemote.isConnected)")
            return SpotifyRemoteError.notConnected
        }
        return await withCheckedContinuation { continuation in
            let box = TransportResumeBox()
            playerAPI.play(uri) { _, error in
                guard box.claim() else { return }
                continuation.resume(returning: error)
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 4.0) {
                guard box.claim() else { return }
                continuation.resume(returning: SpotifyRemoteError.playFailed)
            }
        }
    }

    func pause() async {
        guard let playerAPI = appRemote.playerAPI else { return }
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            playerAPI.pause { _, _ in
                continuation.resume()
            }
        }
    }

    func resume() async throws {
        guard let playerAPI = appRemote.playerAPI else {
            recordDiagnostic("resume playerAPI nil connected=\(appRemote.isConnected)")
            throw SpotifyRemoteError.notConnected
        }
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            playerAPI.resume { _, error in
                if let error {
                    continuation.resume(throwing: error)
                } else {
                    continuation.resume()
                }
            }
        }
    }

    func seekToStart() async throws {
        guard let playerAPI = appRemote.playerAPI else {
            throw SpotifyRemoteError.notConnected
        }
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            playerAPI.seek(toPosition: 0) { _, error in
                if let error {
                    continuation.resume(throwing: error)
                } else {
                    continuation.resume()
                }
            }
        }
    }

    func fetchPlayerState() async -> PlaybackObservation? {
        guard appRemote.isConnected else { return nil }
        guard let playerAPI = appRemote.playerAPI else {
            recordDiagnostic("playerState fetch playerAPI nil")
            return nil
        }
        return await withCheckedContinuation { continuation in
            let box = TransportResumeBox()
            playerAPI.getPlayerState { result, error in
                guard box.claim() else { return }
                if let error {
                    self.recordDiagnostic("playerState fetch error \(error.localizedDescription)")
                }
                continuation.resume(returning: Self.observation(from: result))
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) {
                guard box.claim() else { return }
                self.recordDiagnostic("playerState fetch timeout")
                continuation.resume(returning: nil)
            }
        }
    }

    func subscribeToPlayerState() {
        guard !subscribedToPlayerState else { return }
        guard let playerAPI = appRemote.playerAPI else {
            if appRemote.isConnected {
                recordDiagnostic("playerState subscribe playerAPI nil")
            }
            scheduleSubscribeRetry()
            return
        }
        subscribeAttempts = 0
        playerAPI.delegate = self
        subscribedToPlayerState = true
        playerAPI.subscribe(toPlayerState: { _, error in
            if let error {
                self.recordDiagnostic("playerState subscribe error \(error.localizedDescription)")
            }
        })
    }

    private var subscribedToPlayerState = false
    private var subscribeAttempts = 0

    private func scheduleSubscribeRetry() {
        guard !subscribedToPlayerState, subscribeAttempts < 8 else { return }
        subscribeAttempts += 1
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { [weak self] in
            self?.subscribeToPlayerState()
        }
    }

    func accessToken(from url: URL) -> String? {
        let parameters = appRemote.authorizationParameters(from: url)
        let token = parameters?[SPTAppRemoteAccessTokenKey] as? String
        guard let token, !token.isEmpty else { return nil }
        return token
    }

    func authorizationFailed(from url: URL) -> Bool {
        let parameters = appRemote.authorizationParameters(from: url)
        return parameters?[SPTAppRemoteErrorDescriptionKey] != nil
    }

    private func recordDiagnostic(_ message: String) {
        Task { @MainActor in
            PlaybackDiagnostics.shared.record(message)
        }
    }

    private static func observation(from result: Any?) -> PlaybackObservation? {
        guard let state = result as? SPTAppRemotePlayerState else { return nil }
        return observation(from: state)
    }

    private static func observation(from state: SPTAppRemotePlayerState) -> PlaybackObservation {
        PlaybackObservation(
            trackURI: state.track.uri,
            isPaused: state.isPaused,
            positionMs: Int(state.playbackPosition),
            durationMs: Int(state.track.duration),
            sampledAtMs: Int(Date().timeIntervalSince1970 * 1000)
        )
    }
}

extension SpotifyAppRemoteTransport: SPTAppRemoteDelegate {
    func appRemoteDidEstablishConnection(_ appRemote: SPTAppRemote) {
        subscribedToPlayerState = false
        subscribeToPlayerState()
        onConnected?()
    }

    func appRemote(_ appRemote: SPTAppRemote, didFailConnectionAttemptWithError error: Error?) {
        lastConnectError = error?.localizedDescription
        onConnectFailed?()
    }

    func appRemote(_ appRemote: SPTAppRemote, didDisconnectWithError error: Error?) {
        subscribedToPlayerState = false
        onDisconnected?()
    }
}

extension SpotifyAppRemoteTransport: SPTAppRemotePlayerStateDelegate {
    func playerStateDidChange(_ playerState: SPTAppRemotePlayerState) {
        onPlayerState?(Self.observation(from: playerState))
    }
}

final class TransportResumeBox: @unchecked Sendable {
    private let lock = NSLock()
    private var resumed = false

    func claim() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        if resumed { return false }
        resumed = true
        return true
    }
}
