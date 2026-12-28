import Foundation
import SpotifyiOS

/// App Remote and the wake-Spotify call, isolated so tests can drive a fake Spotify.
/// Every call that can reach UIKit or the Spotify SDK stays on the main actor.
@MainActor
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

/// Records App Remote diagnostics without capturing a transport instance in SDK callbacks.
enum AppRemoteLog {
    static func record(_ message: String) {
        let text = message
        DispatchQueue.main.async {
            MainActor.assumeIsolated {
                PlaybackDiagnostics.shared.record(text)
            }
        }
    }
}

/// Holds the Spotify SDK object so async callbacks do not capture the transport.
private final class AppRemoteBox: @unchecked Sendable {
    let remote: SPTAppRemote
    init(_ remote: SPTAppRemote) { self.remote = remote }
}

/// Live Spotify iOS SDK transport.
@MainActor
final class SpotifyAppRemoteTransport: NSObject, SpotifyTransport {
    private let appRemote: SPTAppRemote
    private let remoteBox: AppRemoteBox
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
        self.remoteBox = AppRemoteBox(appRemote)
        super.init()
        appRemote.delegate = self
    }

    func connect() {
        Self.onMain { [appRemote] in
            appRemote.connect()
        }
    }

    func disconnect() {
        subscribedToPlayerState = false
        subscribeAttempts = 0
        Self.onMain { [appRemote] in
            appRemote.disconnect()
        }
    }

    func authorizeAndPlayURI(_ uri: String) async -> Bool {
        let box = remoteBox
        return await withCheckedContinuation { continuation in
            DispatchQueue.main.async {
                // authorizeAndPlayURI opens Spotify through UIApplication.openURL.
                box.remote.authorizeAndPlayURI(uri) { installed in
                    continuation.resume(returning: installed)
                }
            }
        }
    }

    func play(uri: String) async -> Error? {
        let box = remoteBox
        return await withCheckedContinuation { continuation in
            DispatchQueue.main.async {
                guard let playerAPI = box.remote.playerAPI else {
                    AppRemoteLog.record("play playerAPI nil connected=\(box.remote.isConnected)")
                    continuation.resume(returning: SpotifyRemoteError.notConnected)
                    return
                }
                let resumeBox = TransportResumeBox()
                playerAPI.play(uri) { _, error in
                    guard resumeBox.claim() else { return }
                    continuation.resume(returning: error)
                }
                DispatchQueue.main.asyncAfter(deadline: .now() + 4.0) {
                    guard resumeBox.claim() else { return }
                    continuation.resume(returning: SpotifyRemoteError.playFailed)
                }
            }
        }
    }

    func pause() async {
        let box = remoteBox
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            DispatchQueue.main.async {
                guard let playerAPI = box.remote.playerAPI else {
                    continuation.resume()
                    return
                }
                playerAPI.pause { _, _ in
                    continuation.resume()
                }
            }
        }
    }

    func resume() async throws {
        let box = remoteBox
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            DispatchQueue.main.async {
                guard let playerAPI = box.remote.playerAPI else {
                    AppRemoteLog.record("resume playerAPI nil connected=\(box.remote.isConnected)")
                    continuation.resume(throwing: SpotifyRemoteError.notConnected)
                    return
                }
                playerAPI.resume { _, error in
                    if let error {
                        continuation.resume(throwing: error)
                    } else {
                        continuation.resume()
                    }
                }
            }
        }
    }

    func seekToStart() async throws {
        let box = remoteBox
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            DispatchQueue.main.async {
                guard let playerAPI = box.remote.playerAPI else {
                    continuation.resume(throwing: SpotifyRemoteError.notConnected)
                    return
                }
                playerAPI.seek(toPosition: 0) { _, error in
                    if let error {
                        continuation.resume(throwing: error)
                    } else {
                        continuation.resume()
                    }
                }
            }
        }
    }

    func fetchPlayerState() async -> PlaybackObservation? {
        guard appRemote.isConnected else { return nil }
        let box = remoteBox
        return await withCheckedContinuation { continuation in
            DispatchQueue.main.async {
                guard let playerAPI = box.remote.playerAPI else {
                    AppRemoteLog.record("playerState fetch playerAPI nil")
                    continuation.resume(returning: nil)
                    return
                }
                let resumeBox = TransportResumeBox()
                playerAPI.getPlayerState { result, error in
                    guard resumeBox.claim() else { return }
                    if let error {
                        AppRemoteLog.record("playerState fetch error \(error.localizedDescription)")
                    }
                    continuation.resume(returning: SpotifyAppRemoteTransport.observation(from: result))
                }
                DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) {
                    guard resumeBox.claim() else { return }
                    AppRemoteLog.record("playerState fetch timeout")
                    continuation.resume(returning: nil)
                }
            }
        }
    }

    func subscribeToPlayerState() {
        guard !subscribedToPlayerState else { return }
        guard let playerAPI = appRemote.playerAPI else {
            if appRemote.isConnected {
                AppRemoteLog.record("playerState subscribe playerAPI nil")
            }
            scheduleSubscribeRetry()
            return
        }
        subscribeAttempts = 0
        playerAPI.delegate = self
        subscribedToPlayerState = true
        playerAPI.subscribe(toPlayerState: { _, error in
            if let error {
                AppRemoteLog.record("playerState subscribe error \(error.localizedDescription)")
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

    private static func onMain(_ work: @escaping @MainActor () -> Void) {
        if Thread.isMainThread {
            MainActor.assumeIsolated(work)
        } else {
            DispatchQueue.main.async {
                MainActor.assumeIsolated(work)
            }
        }
    }

    nonisolated private static func observation(from result: Any?) -> PlaybackObservation? {
        guard let state = result as? SPTAppRemotePlayerState else { return nil }
        return observation(from: state)
    }

    nonisolated private static func observation(from state: SPTAppRemotePlayerState) -> PlaybackObservation {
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
    nonisolated func appRemoteDidEstablishConnection(_ appRemote: SPTAppRemote) {
        DispatchQueue.main.async { [weak self] in
            MainActor.assumeIsolated {
                guard let self else { return }
                self.subscribedToPlayerState = false
                self.subscribeToPlayerState()
                self.onConnected?()
            }
        }
    }

    nonisolated func appRemote(_ appRemote: SPTAppRemote, didFailConnectionAttemptWithError error: Error?) {
        let detail = error?.localizedDescription
        DispatchQueue.main.async { [weak self] in
            MainActor.assumeIsolated {
                self?.lastConnectError = detail
                self?.onConnectFailed?()
            }
        }
    }

    nonisolated func appRemote(_ appRemote: SPTAppRemote, didDisconnectWithError error: Error?) {
        DispatchQueue.main.async { [weak self] in
            MainActor.assumeIsolated {
                self?.subscribedToPlayerState = false
                self?.onDisconnected?()
            }
        }
    }
}

extension SpotifyAppRemoteTransport: SPTAppRemotePlayerStateDelegate {
    nonisolated func playerStateDidChange(_ playerState: SPTAppRemotePlayerState) {
        let observation = Self.observation(from: playerState)
        DispatchQueue.main.async { [weak self] in
            MainActor.assumeIsolated {
                self?.onPlayerState?(observation)
            }
        }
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
