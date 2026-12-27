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

/// Controls Spotify through App Remote.
/// Playback stays in Spotify; this object never surfaces track metadata to the UI.
@MainActor
final class SpotifyRemote: ObservableObject {
    @Published private(set) var isConnected = false
    @Published private(set) var isAuthorized = false
    @Published private(set) var snapshot = HiddenPlaybackSnapshot.idle
    @Published private(set) var phase: PlaybackPhase = .idle

    private let transport: SpotifyTransport
    private let sessionManager: SPTSessionManager?
    private let timing: PlaybackTiming
    private var connectWaiters: [UUID: CheckedContinuation<Bool, Never>] = [:]
    private var pendingTrackURI: String?
    private var requestedTrackURI: String?
    private var lastObservation: PlaybackObservation?
    private var authorizeInFlight = false
    private var playInFlight = false
    private var connectRetries = 0
    /// Bumped for every scan. Late wake, connect, and play callbacks from an older scan are ignored.
    private var playEpoch = 0
    private var confirmedEpoch = 0

    init(
        transport: SpotifyTransport? = nil,
        timing: PlaybackTiming = .production,
        accessToken: String? = AppPreferences.accessToken
    ) {
        self.timing = timing
        if let transport {
            self.transport = transport
            self.sessionManager = nil
        } else {
            let configuration = SPTConfiguration(
                clientID: SpotifyConfig.clientID,
                redirectURL: SpotifyConfig.redirectURL
            )
            // Leave playURI unset so Connect only authorizes. A scan is what starts a card's song.
            configuration.playURI = nil
            let appRemote = SPTAppRemote(configuration: configuration, logLevel: .none)
            self.transport = SpotifyAppRemoteTransport(appRemote: appRemote)
            let session = SPTSessionManager(configuration: configuration, delegate: nil)
            self.sessionManager = session
        }
        superInit(accessToken: accessToken)
        sessionManager?.delegate = sessionDelegate
    }

    // sessionDelegate is assigned after init body pieces; keep a stored object.
    private let sessionDelegate = SessionDelegate()

    private func superInit(accessToken: String?) {
        transport.onConnected = { [weak self] in
            Task { @MainActor in
                self?.handleConnected()
            }
        }
        transport.onConnectFailed = { [weak self] in
            Task { @MainActor in
                self?.handleConnectFailed()
            }
        }
        transport.onDisconnected = { [weak self] in
            Task { @MainActor in
                self?.isConnected = false
            }
        }
        transport.onPlayerState = { [weak self] observation in
            Task { @MainActor in
                self?.apply(observation)
            }
        }
        sessionDelegate.owner = self
        if let accessToken, !accessToken.isEmpty {
            transport.accessToken = accessToken
            isAuthorized = true
        }
    }

    var hasAccessToken: Bool {
        !(transport.accessToken ?? "").isEmpty || AppPreferences.accessToken != nil
    }

    var isPlayingRequestedTrack: Bool {
        guard let requestedTrackURI else { return false }
        return PlaybackReconciler.confirm(requestedURI: requestedTrackURI, observation: lastObservation) == .requestedTrackPlaying
    }

    func confirmRequestedTrackPlaying(_ trackId: String) async -> Bool {
        let uri = "spotify:track:\(trackId)"
        requestedTrackURI = uri
        if isPlayingRequestedTrack { return true }
        _ = await connectAndWait(timeoutSeconds: timing.connectRetrySeconds)
        transport.subscribeToPlayerState()
        return await waitForRequestedTrack(uri, timeoutSeconds: timing.confirmSeconds)
    }

    func handleOpenURL(_ url: URL) {
        if let token = transport.accessToken(from: url) {
            applyToken(token)
            connectIfPossible()
            Task { await self.finishWakeIfNeeded() }
            return
        }
        if transport.authorizationFailed(from: url) {
            authorizeInFlight = false
            advance(.wakeRejected)
            return
        }
        _ = sessionManager?.application(UIApplication.shared, open: url, options: [:])
    }

    func authorizeForConnect() {
        sessionManager?.initiateSession(with: [.appRemoteControl], options: .clientOnly, campaign: nil)
    }

    func disconnectUser() {
        pendingTrackURI = nil
        authorizeInFlight = false
        if transport.isConnected {
            transport.disconnect()
        }
        transport.accessToken = nil
        AppPreferences.clearSpotify()
        isAuthorized = false
        isConnected = false
        snapshot = .idle
        phase = .idle
    }

    func appBecameActive() {
        if transport.isConnected {
            transport.subscribeToPlayerState()
            refreshSnapshot()
        } else {
            connectIfPossible()
        }
        guard authorizeInFlight || phase == .waitingForSpotifyReturn || phase == .reconnecting else { return }
        advance(.spotifyReturned)
        Task { await self.finishWakeIfNeeded() }
    }

    func appWentBackground() {
        // Keep the socket while a scan is waking Spotify or confirming playback.
        if authorizeInFlight || playInFlight { return }
        if transport.isConnected {
            transport.disconnect()
        }
        isConnected = false
    }

    func play(trackId: String) async throws {
        let uri = "spotify:track:\(trackId)"
        playEpoch += 1
        confirmedEpoch = 0
        let epoch = playEpoch
        pendingTrackURI = uri
        requestedTrackURI = uri
        phase = .idle
        playInFlight = true
        defer {
            if epoch == playEpoch {
                playInFlight = false
                pendingTrackURI = nil
            }
        }

        advance(.scan(connected: transport.isConnected, hasToken: hasAccessToken))

        do {
            if transport.isConnected {
                try await playAndConfirm(uri, epoch: epoch)
            } else if hasAccessToken, await connectAndWait(timeoutSeconds: timing.connectProbeSeconds) {
                advance(.connectSucceeded)
                try await playAndConfirm(uri, epoch: epoch)
            } else {
                if hasAccessToken {
                    advance(.connectFailed)
                }
                try await wakeAndConfirm(uri, epoch: epoch)
            }
            guard epoch == playEpoch else { return }
            markConfirmed(epoch)
            await fillDurationIfNeeded(epoch: epoch)
        } catch {
            guard epoch == playEpoch else { return }
            let alreadyPlaying = isPlayingRequestedTrack
            let confirmedLater = await waitForRequestedTrack(uri, timeoutSeconds: timing.confirmSeconds)
            if alreadyPlaying || confirmedLater {
                markConfirmed(epoch)
                await fillDurationIfNeeded(epoch: epoch)
                return
            }
            if phase != .failed {
                advance(.retriesExhausted)
            }
            throw error
        }
    }

    private func markConfirmed(_ epoch: Int) {
        guard epoch == playEpoch else { return }
        confirmedEpoch = epoch
        advance(.requestedTrackPlaying)
        snapshot.isPlaying = true
    }

    /// A newer scan replaces this play. Confirmation itself must not skip connect and subscribe.
    private func isStale(_ epoch: Int) -> Bool {
        epoch != playEpoch
    }

    func pause() async {
        guard transport.isConnected else { return }
        await transport.pause()
        snapshot.isPlaying = false
    }

    func resume() async throws {
        if !transport.isConnected {
            let connected = await connectAndWait(timeoutSeconds: timing.connectRetrySeconds)
            if !connected {
                if let uri = requestedTrackURI {
                    playEpoch += 1
                    confirmedEpoch = 0
                    let epoch = playEpoch
                    playInFlight = true
                    defer {
                        if epoch == playEpoch {
                            playInFlight = false
                        }
                    }
                    try await wakeAndConfirm(uri, epoch: epoch)
                    return
                }
                throw SpotifyRemoteError.notConnected
            }
        }
        try await transport.resume()
        snapshot.isPlaying = true
    }

    func restart() async throws {
        if !transport.isConnected {
            let connected = await connectAndWait(timeoutSeconds: timing.connectRetrySeconds)
            if !connected {
                throw SpotifyRemoteError.notConnected
            }
        }
        try await transport.seekToStart()
        if snapshot.isPlaying == false {
            try await resume()
        }
        snapshot.progressMs = 0
        snapshot.isPlaying = true
    }

    func refreshSnapshot() {
        if transport.isConnected {
            transport.subscribeToPlayerState()
        }
        Task { @MainActor in
            guard self.transport.isConnected else { return }
            if let observation = await self.transport.fetchPlayerState() {
                self.apply(observation)
            }
        }
    }

    fileprivate func applyToken(_ token: String) {
        transport.accessToken = token
        AppPreferences.accessToken = token
        isAuthorized = true
        if !AppPreferences.onboarded {
            AppPreferences.afterAuth = true
        }
    }

    fileprivate func refreshAuthorizationFlag() {
        isAuthorized = hasAccessToken
    }

    fileprivate func connectIfPossible() {
        guard hasAccessToken, !transport.isConnected else { return }
        if transport.accessToken == nil {
            transport.accessToken = AppPreferences.accessToken
        }
        transport.connect()
    }

    private func playAndConfirm(_ uri: String, epoch: Int) async throws {
        phase = .issuingPlay
        transport.subscribeToPlayerState()
        if await waitForRequestedTrack(uri, timeoutSeconds: min(0.6, timing.confirmSeconds)) {
            return
        }

        var lastCallbackFailed = false
        for attempt in 1...PlaybackReconciler.maxAttempts {
            if isStale(epoch) || isPlayingRequestedTrack { return }
            phase = .issuingPlay
            lastCallbackFailed = await playUntilConfirmedOrCallback(uri, epoch: epoch)
            if isPlayingRequestedTrack { return }
            phase = .confirmingPlayback
            let confirmed = await waitForRequestedTrack(uri, timeoutSeconds: timing.confirmSeconds)
            let decision = PlaybackReconciler.decide(
                confirmation: PlaybackReconciler.confirm(requestedURI: uri, observation: lastObservation),
                callbackFailed: lastCallbackFailed,
                attempt: attempt
            )
            if confirmed || decision == .succeeded || isPlayingRequestedTrack {
                return
            }
            if decision == .failed { break }

            // A dropped connection after play-uri is common. Reconnect, and wake if Spotify died.
            if transport.isConnected {
                transport.disconnect()
            }
            isConnected = false
            if await connectAndWait(timeoutSeconds: timing.connectRetrySeconds) {
                transport.subscribeToPlayerState()
                continue
            }
            try await wakeAndConfirm(uri, epoch: epoch)
            return
        }

        let playingNow = isPlayingRequestedTrack
        let playingLater = await waitForRequestedTrack(uri, timeoutSeconds: timing.confirmSeconds)
        if playingNow || playingLater {
            return
        }
        if isStale(epoch) { return }
        throw lastCallbackFailed ? SpotifyRemoteError.playFailed : SpotifyRemoteError.notConnected
    }

    /// Start the track, but finish as soon as player state shows it playing.
    /// A play callback that arrives later is ignored once that confirmation exists.
    private func playUntilConfirmedOrCallback(_ uri: String, epoch: Int) async -> Bool {
        let callback = Task { await self.transport.play(uri: uri) }
        let deadline = Date().addingTimeInterval(timing.confirmSeconds)
        while Date() < deadline {
            if isPlayingRequestedTrack || isStale(epoch) {
                return false
            }
            if let observation = await transport.fetchPlayerState() {
                apply(observation)
                if isPlayingRequestedTrack { return false }
            }
            if callback.isCancelled { break }
            try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
            if callback.isCancelled { break }
        }
        let error = await callback.value
        if isPlayingRequestedTrack || isStale(epoch) { return false }
        if error != nil {
            advance(.playCallbackFailed)
            return true
        }
        return false
    }

    /// Cold path. App Remote cannot wake a killed Spotify, so this always passes the scanned URI.
    private func wakeAndConfirm(_ uri: String, epoch: Int) async throws {
        phase = .wakingSpotify
        authorizeInFlight = true
        defer {
            if epoch == playEpoch {
                authorizeInFlight = false
            }
        }

        let installed = await transport.authorizeAndPlayURI(uri)
        guard installed else {
            advance(.wakeRejected)
            throw SpotifyRemoteError.notInstalled
        }
        advance(.wakeAccepted)

        let deadline = Date().addingTimeInterval(timing.wakeReturnSeconds)
        while Date() < deadline {
            if isStale(epoch) { return }
            if phase == .failed {
                throw SpotifyRemoteError.authFailed
            }
            phase = .reconnecting
            if await connectAndWait(timeoutSeconds: timing.connectRetrySeconds) {
                advance(.connectSucceeded)
                transport.subscribeToPlayerState()
                refreshSnapshot()
                phase = .confirmingPlayback
                let playingNow = isPlayingRequestedTrack
                let playingLater = await waitForRequestedTrack(uri, timeoutSeconds: timing.confirmSeconds)
                if playingNow || playingLater {
                    return
                }
                // Wake should already have started this URI. If it has not, ask again.
                advance(.requestedTrackNotReady)
                let callbackFailed = await playUntilConfirmedOrCallback(uri, epoch: epoch)
                let playingAfterRetry = isPlayingRequestedTrack
                let playingAfterWait = await waitForRequestedTrack(uri, timeoutSeconds: timing.confirmSeconds)
                if playingAfterRetry || playingAfterWait {
                    return
                }
                if !callbackFailed, lastObservation == nil {
                    return
                }
            }
            try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
        }

        let playingNow = isPlayingRequestedTrack
        let playingLater = await waitForRequestedTrack(uri, timeoutSeconds: timing.confirmSeconds)
        if playingNow || playingLater {
            return
        }
        if isStale(epoch) { return }
        advance(.retriesExhausted)
        throw SpotifyRemoteError.notConnected
    }

    /// Player state often arrives after playback has already started. Keep asking until duration is known.
    private func fillDurationIfNeeded(epoch: Int) async {
        guard epoch == playEpoch, snapshot.durationMs == 0 else { return }
        if transport.isConnected {
            transport.subscribeToPlayerState()
        }
        let deadline = Date().addingTimeInterval(timing.statePollSeconds)
        while Date() < deadline, snapshot.durationMs == 0, epoch == playEpoch {
            if transport.isConnected {
                transport.subscribeToPlayerState()
            }
            if let observation = await transport.fetchPlayerState() {
                apply(observation)
                if snapshot.durationMs > 0 { return }
            }
            try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
        }
    }

    private func finishWakeIfNeeded() async {
        guard authorizeInFlight, let uri = pendingTrackURI ?? requestedTrackURI else { return }
        connectIfPossible()
        _ = uri
    }

    private func connectAndWait(timeoutSeconds: Double) async -> Bool {
        if transport.isConnected { return true }
        connectIfPossible()
        guard hasAccessToken else { return false }
        let waiterID = UUID()
        return await withCheckedContinuation { continuation in
            connectWaiters[waiterID] = continuation
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: UInt64(timeoutSeconds * 1_000_000_000))
                guard let waiter = self.connectWaiters.removeValue(forKey: waiterID) else { return }
                waiter.resume(returning: self.transport.isConnected)
            }
        }
    }

    private func waitForRequestedTrack(_ uri: String, timeoutSeconds: Double) async -> Bool {
        let deadline = Date().addingTimeInterval(timeoutSeconds)
        while Date() < deadline {
            if PlaybackReconciler.confirm(requestedURI: uri, observation: lastObservation) == .requestedTrackPlaying {
                return true
            }
            if let observation = await transport.fetchPlayerState() {
                apply(observation)
                if PlaybackReconciler.confirm(requestedURI: uri, observation: lastObservation) == .requestedTrackPlaying {
                    return true
                }
            }
            try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
        }
        return PlaybackReconciler.confirm(requestedURI: uri, observation: lastObservation) == .requestedTrackPlaying
    }

    private func handleConnected() {
        isConnected = true
        connectRetries = 0
        transport.subscribeToPlayerState()
        flushConnectWaiters(success: true)
        refreshSnapshot()
        if authorizeInFlight {
            advance(.connectSucceeded)
        }
    }

    private func handleConnectFailed() {
        isConnected = false
        // Do not fail waiters immediately. A killed Spotify fails connect, and the scan then wakes it.
        // Retry a couple of times in case the failure was transient and Spotify is actually running.
        if hasAccessToken, connectRetries < 2, !connectWaiters.isEmpty, !authorizeInFlight {
            connectRetries += 1
            transport.connect()
        }
    }

    private func flushConnectWaiters(success: Bool) {
        let waiters = connectWaiters
        connectWaiters.removeAll()
        waiters.values.forEach { $0.resume(returning: success) }
    }

    private func apply(_ observation: PlaybackObservation) {
        lastObservation = observation
        snapshot = HiddenPlayerLogic.snapshot(
            isPaused: observation.isPaused,
            positionMs: observation.positionMs,
            durationMs: observation.durationMs
        )
        if isPlayingRequestedTrack, playInFlight {
            markConfirmed(playEpoch)
        }
    }

    private func advance(_ event: PlaybackEvent) {
        phase = ColdStartPlaybackMachine.reduce(phase, event)
    }
}

private final class SessionDelegate: NSObject, SPTSessionManagerDelegate {
    weak var owner: SpotifyRemote?

    func sessionManager(manager: SPTSessionManager, didInitiate session: SPTSession) {
        Task { @MainActor in
            self.owner?.applyToken(session.accessToken)
            self.owner?.connectIfPossible()
        }
    }

    func sessionManager(manager: SPTSessionManager, didFailWith error: Error) {
        Task { @MainActor in
            self.owner?.refreshAuthorizationFlag()
        }
    }

    func sessionManager(manager: SPTSessionManager, didRenew session: SPTSession) {
        Task { @MainActor in
            self.owner?.applyToken(session.accessToken)
        }
    }
}
