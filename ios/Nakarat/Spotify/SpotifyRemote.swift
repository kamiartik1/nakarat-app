import Foundation
import SpotifyiOS
import UIKit

enum SpotifyRemoteError: LocalizedError, Equatable {
    case notInstalled
    case authFailed
    case notConnected
    case premiumRequired
    case playFailed
    case cancelled

    var errorDescription: String? {
        switch self {
        case .notInstalled: return "spotify_missing"
        case .authFailed: return "auth"
        case .notConnected: return "no_device"
        case .premiumRequired: return "premium"
        case .playFailed: return "play"
        case .cancelled: return "cancelled"
        }
    }
}

/// Controls the Spotify iOS app through App Remote.
/// Playback stays in Spotify; this object never surfaces track metadata to the UI.
@MainActor
final class SpotifyRemote: NSObject, ObservableObject {
    @Published private(set) var isConnected = false
    @Published private(set) var isAuthorized = false
    @Published private(set) var snapshot = HiddenPlaybackSnapshot.idle

    private let appRemote: SPTAppRemote
    private let sessionManager: SPTSessionManager
    private var connectWaiters: [UUID: CheckedContinuation<Bool, Never>] = [:]
    private var playWaiters: [CheckedContinuation<Void, Error>] = []
    private var pendingTrackURI: String?
    private var authorizeInFlight = false
    private var finishingPendingPlay = false

    override init() {
        let configuration = SPTConfiguration(
            clientID: SpotifyConfig.clientID,
            redirectURL: SpotifyConfig.redirectURL
        )
        // Leave playURI unset so Connect only authorizes. A scan is what starts a card's song.
        configuration.playURI = nil
        appRemote = SPTAppRemote(configuration: configuration, logLevel: .none)
        sessionManager = SPTSessionManager(configuration: configuration, delegate: nil)
        super.init()
        appRemote.delegate = self
        sessionManager.delegate = self
        if let token = AppPreferences.accessToken {
            appRemote.connectionParameters.accessToken = token
            isAuthorized = true
        }
    }

    var hasAccessToken: Bool {
        !(appRemote.connectionParameters.accessToken ?? "").isEmpty || AppPreferences.accessToken != nil
    }

    func handleOpenURL(_ url: URL) {
        let parameters = appRemote.authorizationParameters(from: url)
        if let token = parameters?[SPTAppRemoteAccessTokenKey] as? String, !token.isEmpty {
            applyToken(token)
            connectIfPossible()
            Task { await self.finishPendingPlayIfNeeded() }
            return
        }
        if parameters?[SPTAppRemoteErrorDescriptionKey] != nil {
            failPendingPlay(SpotifyRemoteError.authFailed)
            authorizeInFlight = false
            return
        }
        _ = sessionManager.application(UIApplication.shared, open: url, options: [:])
    }

    func authorizeForConnect() {
        sessionManager.initiateSession(with: [.appRemoteControl], options: .clientOnly, campaign: nil)
    }

    func disconnectUser() {
        pendingTrackURI = nil
        authorizeInFlight = false
        if appRemote.isConnected {
            appRemote.disconnect()
        }
        appRemote.connectionParameters.accessToken = nil
        AppPreferences.clearSpotify()
        isAuthorized = false
        isConnected = false
        snapshot = .idle
    }

    func appBecameActive() {
        connectIfPossible()
        guard authorizeInFlight else { return }
        Task { @MainActor in
            // The callback URL can arrive just after the app becomes active.
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            guard self.authorizeInFlight else { return }
            if self.hasAccessToken || self.appRemote.isConnected {
                await self.finishPendingPlayIfNeeded()
                return
            }
            // User came back without approving. Do not fail while Spotify is
            // still in front; this path only runs after Nakarat is active again.
            self.authorizeInFlight = false
            self.failPendingPlay(SpotifyRemoteError.authFailed)
        }
    }

    func appWentBackground() {
        // Keep the token. Drop the socket so Spotify can idle cleanly, then
        // reconnect as soon as Nakarat is in front again. Leave an in-flight
        // authorizeAndPlayURI alone so approving Spotify is not treated as a failure.
        if authorizeInFlight { return }
        if appRemote.isConnected {
            appRemote.disconnect()
        }
        isConnected = false
    }

    func play(trackId: String) async throws {
        let uri = "spotify:track:\(trackId)"
        pendingTrackURI = uri

        do {
            switch SpotifyPlayPlanner.plan(isRemoteConnected: appRemote.isConnected, hasAccessToken: hasAccessToken) {
            case .playOnRemote:
                try await playOnRemote(uri)
                pendingTrackURI = nil
            case .reconnectThenPlay:
                let connected = await connectAndWait(timeoutSeconds: 2.5)
                if connected || appRemote.isConnected {
                    try await playOnRemote(uri)
                    pendingTrackURI = nil
                } else {
                    try await wakeSpotify(uri: uri)
                }
            case .wakeSpotifyAndPlay:
                try await wakeSpotify(uri: uri)
            }
            authorizeInFlight = false
        } catch {
            pendingTrackURI = nil
            authorizeInFlight = false
            throw error
        }
    }

    func pause() async {
        guard appRemote.isConnected, let playerAPI = appRemote.playerAPI else { return }
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            playerAPI.pause { _, _ in
                continuation.resume()
            }
        }
        snapshot.isPlaying = false
    }

    func resume() async throws {
        if !appRemote.isConnected {
            let connected = await connectAndWait(timeoutSeconds: 2.5)
            if !connected {
                if let uri = pendingTrackURI {
                    try await wakeSpotify(uri: uri)
                    return
                }
                throw SpotifyRemoteError.notConnected
            }
        }
        guard let playerAPI = appRemote.playerAPI else {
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
        snapshot.isPlaying = true
    }

    func restart() async throws {
        if !appRemote.isConnected {
            let connected = await connectAndWait(timeoutSeconds: 2.5)
            if !connected {
                throw SpotifyRemoteError.notConnected
            }
        }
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
        if snapshot.isPlaying == false {
            try await resume()
        }
        snapshot.progressMs = 0
        snapshot.isPlaying = true
    }

    func refreshSnapshot() {
        guard appRemote.isConnected else { return }
        appRemote.playerAPI?.getPlayerState { [weak self] result, _ in
            guard let self, let state = result as? SPTAppRemotePlayerState else { return }
            Task { @MainActor in
                self.apply(state)
            }
        }
    }

    private func applyToken(_ token: String) {
        appRemote.connectionParameters.accessToken = token
        AppPreferences.accessToken = token
        isAuthorized = true
        if !AppPreferences.onboarded {
            AppPreferences.afterAuth = true
        }
    }

    private func connectIfPossible() {
        guard hasAccessToken, !appRemote.isConnected else { return }
        if appRemote.connectionParameters.accessToken == nil {
            appRemote.connectionParameters.accessToken = AppPreferences.accessToken
        }
        appRemote.connect()
    }

    private func connectAndWait(timeoutSeconds: Double) async -> Bool {
        if appRemote.isConnected { return true }
        connectIfPossible()
        let waiterID = UUID()
        return await withCheckedContinuation { continuation in
            connectWaiters[waiterID] = continuation
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: UInt64(timeoutSeconds * 1_000_000_000))
                guard let waiter = self.connectWaiters.removeValue(forKey: waiterID) else { return }
                waiter.resume(returning: self.appRemote.isConnected)
            }
        }
    }

    private func playOnRemote(_ uri: String) async throws {
        guard let playerAPI = appRemote.playerAPI else {
            throw SpotifyRemoteError.notConnected
        }
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            playerAPI.play(uri) { _, error in
                if let error {
                    continuation.resume(throwing: Self.mapPlayerError(error))
                } else {
                    continuation.resume()
                }
            }
        }
        snapshot.isPlaying = true
        snapshot.progressMs = 0
        refreshSnapshot()
    }

    private func wakeSpotify(uri: String) async throws {
        pendingTrackURI = uri
        authorizeInFlight = true
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            playWaiters.append(continuation)
            appRemote.authorizeAndPlayURI(uri) { installed in
                if !installed {
                    Task { @MainActor in
                        self.authorizeInFlight = false
                        self.failPendingPlay(SpotifyRemoteError.notInstalled)
                    }
                }
            }
        }
    }

    private func finishPendingPlayIfNeeded() async {
        guard !finishingPendingPlay, let uri = pendingTrackURI else { return }
        finishingPendingPlay = true
        defer { finishingPendingPlay = false }
        let connected = await connectAndWait(timeoutSeconds: 4)
        guard connected else {
            // Stay pending while the user is still approving Spotify. A later
            // connection callback or return to the app retries this play.
            if authorizeInFlight { return }
            failPendingPlay(SpotifyRemoteError.notConnected)
            return
        }
        do {
            try await playOnRemote(uri)
            pendingTrackURI = nil
            authorizeInFlight = false
            succeedPendingPlay()
        } catch {
            failPendingPlay(error)
        }
    }

    private func succeedPendingPlay() {
        let waiters = playWaiters
        playWaiters.removeAll()
        waiters.forEach { $0.resume() }
    }

    private func failPendingPlay(_ error: Error) {
        pendingTrackURI = nil
        authorizeInFlight = false
        let waiters = playWaiters
        playWaiters.removeAll()
        waiters.forEach { $0.resume(throwing: error) }
    }

    private func flushConnectWaiters(success: Bool) {
        let waiters = connectWaiters
        connectWaiters.removeAll()
        waiters.values.forEach { $0.resume(returning: success) }
    }

    private func apply(_ state: SPTAppRemotePlayerState) {
        snapshot = HiddenPlayerLogic.snapshot(
            isPaused: state.isPaused,
            positionMs: Int(state.playbackPosition),
            durationMs: Int(state.track.duration)
        )
    }

    private static func mapPlayerError(_ error: Error) -> Error {
        let ns = error as NSError
        if ns.localizedDescription.lowercased().contains("premium") {
            return SpotifyRemoteError.premiumRequired
        }
        return SpotifyRemoteError.playFailed
    }
}

extension SpotifyRemote: SPTAppRemoteDelegate {
    nonisolated func appRemoteDidEstablishConnection(_ appRemote: SPTAppRemote) {
        Task { @MainActor in
            self.isConnected = true
            self.appRemote.playerAPI?.delegate = self
            self.appRemote.playerAPI?.subscribe(toPlayerState: { _, _ in })
            if self.appRemote.playerAPI == nil {
                self.flushConnectWaiters(success: false)
                return
            }
            self.flushConnectWaiters(success: true)
            self.refreshSnapshot()
            await self.finishPendingPlayIfNeeded()
        }
    }

    nonisolated func appRemote(_ appRemote: SPTAppRemote, didFailConnectionAttemptWithError error: Error?) {
        Task { @MainActor in
            self.isConnected = false
            self.flushConnectWaiters(success: false)
        }
    }

    nonisolated func appRemote(_ appRemote: SPTAppRemote, didDisconnectWithError error: Error?) {
        Task { @MainActor in
            self.isConnected = false
        }
    }
}

extension SpotifyRemote: SPTAppRemotePlayerStateDelegate {
    nonisolated func playerStateDidChange(_ playerState: SPTAppRemotePlayerState) {
        Task { @MainActor in
            self.apply(playerState)
        }
    }
}

extension SpotifyRemote: SPTSessionManagerDelegate {
    nonisolated func sessionManager(manager: SPTSessionManager, didInitiate session: SPTSession) {
        Task { @MainActor in
            self.applyToken(session.accessToken)
            self.connectIfPossible()
        }
    }

    nonisolated func sessionManager(manager: SPTSessionManager, didFailWith error: Error) {
        Task { @MainActor in
            self.isAuthorized = self.hasAccessToken
        }
    }

    nonisolated func sessionManager(manager: SPTSessionManager, didRenew session: SPTSession) {
        Task { @MainActor in
            self.applyToken(session.accessToken)
        }
    }
}
