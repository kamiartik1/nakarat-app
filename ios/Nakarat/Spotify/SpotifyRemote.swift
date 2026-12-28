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
    private var rulesBrowseActive = false
    private var connectRetries = 0
    /// Bumped for every scan. Late wake, connect, and play callbacks from an older scan are ignored.
    private var playEpoch = 0
    private var confirmedEpoch = 0
    /// Incremented on every play, pause, and resume. A player-state sample from an older command is ignored.
    private var commandSerial = 0
    private var expectPaused = false
    /// False until player state matches the latest play, pause, or resume.
    private var commandSettled = true
    private(set) var playbackSerial = 0
    /// Track URI observed immediately before the current play call. Used to accept a relinked URI.
    private var trackURIBeforePlay: String?
    private var sawPlayingState = false
    /// First relinked URI accepted in this play epoch. Later skips are ignored.
    private var acceptedRelinkURI: String?
    private var settleUntil = Date.distantPast
    @Published private(set) var lastAuthFailure: SpotifyAuthFailure?
    @Published private(set) var lastAuthErrorDetail: String?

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
            // Defer published state until after the current SwiftUI update.
            DispatchQueue.main.async {
                PlaybackDiagnostics.shared.record("connect")
                self?.handleConnected()
            }
        }
        transport.onConnectFailed = { [weak self] in
            DispatchQueue.main.async {
                self?.handleConnectFailed()
            }
        }
        transport.onDisconnected = { [weak self] in
            DispatchQueue.main.async {
                PlaybackDiagnostics.shared.record("disconnect")
                self?.isConnected = false
            }
        }
        transport.onPlayerState = { [weak self] observation in
            DispatchQueue.main.async {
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
        return PlaybackReconciler.playbackStarted(
            requestedURI: requestedTrackURI,
            observation: lastObservation,
            trackURIBeforePlay: trackURIBeforePlay,
            acceptedRelinkURI: acceptedRelinkURI
        )
    }

    var isPlaybackConfirmed: Bool { isPlayingRequestedTrack || sawPlayingState }

    func confirmRequestedTrackPlaying(_ trackId: String) async -> Bool {
        let uri = "spotify:track:\(trackId)"
        requestedTrackURI = uri
        if isPlayingRequestedTrack { return true }
        _ = await connectAndWait(timeoutSeconds: timing.connectRetrySeconds)
        subscribeOnce()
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
            let detail = Self.authErrorDetail(from: url)
            recordAuthFailure(detail)
            authorizeInFlight = false
            advance(.wakeRejected)
            return
        }
        // SpotifyRemote is main-actor isolated. The session manager opens URLs through UIKit.
        _ = sessionManager?.application(UIApplication.shared, open: url, options: [:])
    }

    func authorizeForConnect() {
        lastAuthFailure = nil
        lastAuthErrorDetail = nil
        if !Self.isSpotifyInstalled() {
            recordAuthFailure("spotify_not_installed")
            return
        }
        sessionManager?.initiateSession(with: [.appRemoteControl], options: .clientOnly, campaign: nil)
    }

    func cancelPlayWork() {
        playEpoch += 1
        playInFlight = false
        authorizeInFlight = false
        pendingTrackURI = nil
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
            subscribeOnce()
            refreshSnapshot()
        } else {
            connectIfPossible()
        }
        guard authorizeInFlight || phase == .waitingForSpotifyReturn || phase == .reconnecting else { return }
        advance(.spotifyReturned)
        Task { await self.finishWakeIfNeeded() }
    }

    func holdConnectionForRules(_ hold: Bool) {
        rulesBrowseActive = hold
    }

    func appWentBackground() {
        // Keep the socket while a scan is waking Spotify, confirming playback,
        // or the detailed-rules browser is covering the app.
        if authorizeInFlight || playInFlight || rulesBrowseActive { return }
        if transport.isConnected {
            transport.disconnect()
        }
        isConnected = false
    }

    func play(trackId: String) async throws {
        let uri = "spotify:track:\(trackId)"
        playEpoch += 1
        confirmedEpoch = 0
        playbackSerial += 1
        commandSerial += 1
        expectPaused = false
        commandSettled = false
        let epoch = playEpoch
        pendingTrackURI = uri
        requestedTrackURI = uri
        phase = .idle
        playInFlight = true
        lastObservation = nil
        sawPlayingState = false
        trackURIBeforePlay = nil
        acceptedRelinkURI = nil
        settleUntil = Date().addingTimeInterval(timing.settleSeconds)
        PlaybackDiagnostics.shared.record("play requested \(uri)")
        defer {
            if epoch == playEpoch {
                playInFlight = false
                pendingTrackURI = nil
            }
        }

        advance(.scan(connected: transport.isConnected, hasToken: hasAccessToken))

        do {
            if transport.isConnected, await restartIfSameTrack(uri, epoch: epoch) {
                // Same card: seek to the start so audio and the player UI match.
            } else if transport.isConnected {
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
            let matched = await waitForRequestedTrack(uri, timeoutSeconds: timing.confirmSeconds)
            guard matched || isPlayingRequestedTrack else {
                throw SpotifyRemoteError.playFailed
            }
            markConfirmed(epoch)
            await readPlayerStateOnce()
            await pollDurationIfNeeded()
        } catch {
            guard epoch == playEpoch else { return }
            let alreadyPlaying = isPlayingRequestedTrack
            let confirmedLater = await waitForPlaybackStarted(uri, timeoutSeconds: timing.failureWindowSeconds)
            if alreadyPlaying || confirmedLater {
                markConfirmed(epoch)
                await readPlayerStateOnce()
                return
            }
            if phase != .failed {
                advance(.retriesExhausted)
            }
            await readPlayerStateOnce()
            PlaybackDiagnostics.shared.record("play failed \(error.localizedDescription)")
            throw error
        }
    }

    private func markConfirmed(_ epoch: Int) {
        guard epoch == playEpoch else { return }
        confirmedEpoch = epoch
        advance(.requestedTrackPlaying)
        if !expectPaused && (Date() < settleUntil || snapshot.isPlaying || !sawPlayingState) {
            snapshot.isPlaying = true
        }
    }

    /// A newer scan replaces this play. Confirmation itself must not skip connect and subscribe.
    private func isStale(_ epoch: Int) -> Bool {
        epoch != playEpoch
    }

    func pause() async {
        await pause(ifSerial: playbackSerial, source: "user")
    }

    /// A pause started while leaving the player must not stop a song that a newer scan already started.
    func pause(ifSerial serial: Int, source: String = "user") async {
        guard serial == playbackSerial else { return }
        commandSerial += 1
        let serialNow = commandSerial
        expectPaused = true
        commandSettled = false
        snapshot.isPlaying = false
        if !transport.isConnected {
            _ = await connectAndWait(timeoutSeconds: timing.connectRetrySeconds)
        }
        guard serial == playbackSerial, transport.isConnected else { return }
        PlaybackDiagnostics.shared.record("pause sent by \(source)")
        await transport.pause()
        guard serial == playbackSerial, serialNow == commandSerial else { return }
        if let observation = await transport.fetchPlayerState() {
            apply(observation, serial: serialNow)
        }
        if serial == playbackSerial, serialNow == commandSerial {
            snapshot.isPlaying = false
        }
    }

    func resume() async throws {
        commandSerial += 1
        let serialNow = commandSerial
        expectPaused = false
        commandSettled = false
        if !transport.isConnected {
            let connected = await connectAndWait(timeoutSeconds: timing.connectRetrySeconds)
            if !connected {
                if let uri = requestedTrackURI {
                    playEpoch += 1
                    confirmedEpoch = 0
                    playbackSerial += 1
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
        PlaybackDiagnostics.shared.record("resume sent by user")
        do {
            try await transport.resume()
        } catch {
            PlaybackDiagnostics.shared.record("resume error \(error.localizedDescription)")
            guard serialNow == commandSerial else { return }
            // A cold-wake socket can report connected while playerAPI calls fail immediately.
            dropConnection()
            let connected = await connectAndWait(timeoutSeconds: timing.connectRetrySeconds)
            guard connected else { throw error }
            subscribeOnce()
            if let observation = await transport.fetchPlayerState() {
                apply(observation, serial: serialNow)
                if !observation.isPaused,
                   let requested = requestedTrackURI,
                   PlaybackReconciler.sameTrack(observation.trackURI, requested) {
                    if serialNow == commandSerial {
                        snapshot.isPlaying = true
                    }
                    return
                }
            }
            try await transport.resume()
        }
        guard serialNow == commandSerial else { return }
        if let observation = await transport.fetchPlayerState() {
            apply(observation, serial: serialNow)
        }
        if serialNow == commandSerial {
            snapshot.isPlaying = true
        }
    }

    func restart() async throws {
        if !transport.isConnected {
            let connected = await connectAndWait(timeoutSeconds: timing.connectRetrySeconds)
            if !connected {
                throw SpotifyRemoteError.notConnected
            }
        }
        do {
            try await transport.seekToStart()
        } catch {
            PlaybackDiagnostics.shared.record("restart error \(error.localizedDescription)")
            dropConnection()
            let connected = await connectAndWait(timeoutSeconds: timing.connectRetrySeconds)
            guard connected else { throw error }
            subscribeOnce()
            try await transport.seekToStart()
        }
        if snapshot.isPlaying == false {
            try await resume()
        }
        snapshot.progressMs = 0
        snapshot.isPlaying = true
    }

    /// Read the current Spotify player state without playing, pausing, or seeking.
    /// Reconnects App Remote if the app backgrounded, but does not wake a killed Spotify.
    func readLivePlayback() async -> LivePlaybackReading {
        if !transport.isConnected {
            _ = await connectAndWait(timeoutSeconds: timing.connectRetrySeconds)
        }
        guard transport.isConnected else { return .disconnected }
        subscribeOnce()
        guard let observation = await transport.fetchPlayerState() else {
            return LivePlaybackReading(
                connected: true,
                trackURI: "",
                isPaused: true,
                positionMs: 0,
                durationMs: 0
            )
        }
        apply(observation)
        return LivePlaybackReading(
            connected: true,
            trackURI: observation.trackURI,
            isPaused: observation.isPaused,
            positionMs: observation.positionMs,
            durationMs: observation.durationMs
        )
    }

    private func restartIfSameTrack(_ uri: String, epoch: Int) async -> Bool {
        guard let current = await transport.fetchPlayerState(), PlaybackReconciler.sameTrack(current.trackURI, uri) else {
            return false
        }
        PlaybackDiagnostics.shared.record("scan same track restart requested=\(uri) reported=\(current.trackURI) pos=\(current.positionMs)")
        do {
            try await transport.seekToStart()
            if current.isPaused {
                try await transport.resume()
            }
        } catch {
            return false
        }
        let restarted = await waitUntil(epoch: epoch, timeoutSeconds: timing.confirmSeconds) {
            guard let state = await self.transport.fetchPlayerState() else { return false }
            self.apply(state)
            return PlaybackReconciler.sameTrack(state.trackURI, uri)
                && !state.isPaused
                && state.positionMs < 2_500
        }
        return restarted
    }

    private func pollDurationIfNeeded() async {
        guard snapshot.durationMs == 0 else { return }
        let deadline = Date().addingTimeInterval(1.0)
        while Date() < deadline, snapshot.durationMs == 0 {
            if let observation = await transport.fetchPlayerState() {
                apply(observation)
            }
            if snapshot.durationMs > 0 { return }
            try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
        }
    }

    private func waitUntil(epoch: Int, timeoutSeconds: Double, condition: () async -> Bool) async -> Bool {
        let deadline = Date().addingTimeInterval(timeoutSeconds)
        while Date() < deadline {
            if epoch != playEpoch { return false }
            if await condition() { return true }
            try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
        }
        return await condition()
    }

    func refreshSnapshot() {
        guard transport.isConnected else { return }
        subscribeOnce()
        let serial = commandSerial
        Task { @MainActor in
            guard self.transport.isConnected else { return }
            if let observation = await self.transport.fetchPlayerState() {
                self.apply(observation, serial: serial)
            }
        }
    }

    private func subscribeOnce() {
        guard transport.isConnected else { return }
        transport.subscribeToPlayerState()
    }

    private func readPlayerStateOnce() async {
        guard transport.isConnected else { return }
        subscribeOnce()
        let serial = commandSerial
        if let observation = await transport.fetchPlayerState() {
            apply(observation, serial: serial)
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
        subscribeOnce()

        var lastCallbackFailed = false
        for attempt in 1...PlaybackReconciler.maxAttempts {
            if isStale(epoch) { return }
            phase = .issuingPlay
            // Every scan issues play for the newly scanned URI, even if another song is already active.
            lastCallbackFailed = await playUntilConfirmedOrCallback(uri, epoch: epoch)
            if isPlaybackConfirmed { return }
            phase = .confirmingPlayback
            // A silent socket never delivers player state. Do not spend the full failure window on it.
            let silent = lastCallbackFailed && lastObservation == nil
            let window = silent ? timing.confirmSeconds : (lastCallbackFailed ? timing.failureWindowSeconds : timing.confirmSeconds)
            let confirmed = await waitForPlaybackStarted(uri, timeoutSeconds: window)
            if confirmed || isPlayingRequestedTrack {
                return
            }
            if attempt == PlaybackReconciler.maxAttempts { break }

            // A dropped or silent connection after play-uri is common. Reconnect, and wake if Spotify died.
            if silent {
                PlaybackDiagnostics.shared.record("reconnect silent connection")
            }
            dropConnection()
            if await connectAndWait(timeoutSeconds: timing.connectRetrySeconds) {
                subscribeOnce()
                continue
            }
            try await wakeAndConfirm(uri, epoch: epoch)
            return
        }

        let playingNow = isPlayingRequestedTrack
        let playingLater = await waitForPlaybackStarted(uri, timeoutSeconds: timing.failureWindowSeconds)
        if playingNow || playingLater {
            return
        }
        if isStale(epoch) { return }
        throw SpotifyRemoteError.playFailed
    }

    /// Start the track, but finish as soon as player state shows it playing.
    /// A play callback that arrives later is ignored once that confirmation exists.
    private func playUntilConfirmedOrCallback(_ uri: String, epoch: Int) async -> Bool {
        if trackURIBeforePlay == nil {
            trackURIBeforePlay = lastObservation?.trackURI ?? ""
            if let current = await transport.fetchPlayerState() {
                trackURIBeforePlay = current.trackURI
                apply(current)
            }
        }
        PlaybackDiagnostics.shared.record("playUri sent \(uri)")
        let callback = Task { await self.transport.play(uri: uri) }
        let deadline = Date().addingTimeInterval(timing.confirmSeconds)
        while Date() < deadline {
            if isPlaybackConfirmed || isStale(epoch) {
                return false
            }
            if let observation = await transport.fetchPlayerState() {
                apply(observation)
                if isPlaybackConfirmed {
                    return false
                }
            }
            if callback.isCancelled { break }
            try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
            if callback.isCancelled { break }
        }
        let error = await waitForPlayCallback(callback, timeoutSeconds: timing.playCallbackTimeoutSeconds)
        if let error {
            PlaybackDiagnostics.shared.record("playUri callback error \(error.localizedDescription)")
        } else {
            PlaybackDiagnostics.shared.record("playUri callback ok")
        }
        if isPlaybackConfirmed || isStale(epoch) { return false }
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
                subscribeOnce()
                // authorizeAndPlayURI may already have started this track. Read player state
                // before sending play again, so a cold start does not collide with Spotify.
                if await adoptWakePlaybackIfReady(uri, epoch: epoch) {
                    return
                }
                if lastObservation == nil {
                    // Connected, but the first socket never reported player state.
                    PlaybackDiagnostics.shared.record("reconnect silent connection")
                    dropConnection()
                    try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
                    continue
                }
                phase = .issuingPlay
                // Wake started a different track, or the requested track is not playing yet.
                let callbackFailed = await playUntilConfirmedOrCallback(uri, epoch: epoch)
                if isPlaybackConfirmed {
                    return
                }
                let silent = callbackFailed && lastObservation == nil
                let playingAfterWait = await waitForPlaybackStarted(
                    uri,
                    timeoutSeconds: silent ? timing.confirmSeconds : (callbackFailed ? timing.failureWindowSeconds : timing.confirmSeconds)
                )
                if playingAfterWait || isPlaybackConfirmed {
                    return
                }
                if silent || callbackFailed {
                    PlaybackDiagnostics.shared.record("reconnect after play failed")
                    dropConnection()
                }
            }
            try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
        }

        let playingNow = isPlaybackConfirmed
        let playingLater = await waitForPlaybackStarted(uri, timeoutSeconds: timing.failureWindowSeconds)
        if playingNow || playingLater {
            return
        }
        if isStale(epoch) { return }
        advance(.retriesExhausted)
        throw SpotifyRemoteError.notConnected
    }

    /// After wake, accept playback only when player state already shows the scanned track.
    private func adoptWakePlaybackIfReady(_ uri: String, epoch: Int) async -> Bool {
        let deadline = Date().addingTimeInterval(timing.stateReadySeconds)
        while Date() < deadline {
            if isStale(epoch) { return false }
            if let observation = await transport.fetchPlayerState() {
                apply(observation)
                if isPlaybackStarted(uri) { return true }
                if PlaybackReconciler.sameTrack(observation.trackURI, uri), observation.isPaused {
                    PlaybackDiagnostics.shared.record("wake loaded requested track paused")
                    do {
                        try await transport.resume()
                    } catch {
                        PlaybackDiagnostics.shared.record("wake resume error \(error.localizedDescription)")
                        return false
                    }
                    return await waitForPlaybackStarted(uri, timeoutSeconds: timing.confirmSeconds)
                }
                // A different URI is not this card. The caller issues play for the scanned track.
                return false
            }
            try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
        }
        return isPlaybackStarted(uri)
    }

    private func dropConnection() {
        if transport.isConnected {
            transport.disconnect()
        }
        isConnected = false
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
        await waitForPlaybackStarted(uri, timeoutSeconds: timeoutSeconds)
    }

    private func waitForPlaybackStarted(_ uri: String, timeoutSeconds: Double) async -> Bool {
        let deadline = Date().addingTimeInterval(timeoutSeconds)
        while Date() < deadline {
            if isPlaybackStarted(uri) { return true }
            if let observation = await transport.fetchPlayerState() {
                apply(observation)
                if isPlaybackStarted(uri) { return true }
            }
            try? await Task.sleep(nanoseconds: timing.pollNanoseconds)
        }
        return isPlaybackStarted(uri)
    }

    private func isPlaybackStarted(_ uri: String) -> Bool {
        sawPlayingState || PlaybackReconciler.playbackStarted(
            requestedURI: uri,
            observation: lastObservation,
            trackURIBeforePlay: trackURIBeforePlay,
            acceptedRelinkURI: acceptedRelinkURI
        )
    }

    private func handleConnected() {
        isConnected = true
        connectRetries = 0
        subscribeOnce()
        flushConnectWaiters(success: true)
        refreshSnapshot()
        if authorizeInFlight {
            advance(.connectSucceeded)
        }
    }

    private func handleConnectFailed() {
        isConnected = false
        if let detail = (transport as? SpotifyAppRemoteTransport)?.lastConnectError, !detail.isEmpty {
            PlaybackDiagnostics.shared.record("connect failed \(detail)")
            if lastAuthFailure == nil {
                lastAuthFailure = SpotifyAuthErrorMapper.classify(detail)
                lastAuthErrorDetail = detail
            }
        } else {
            PlaybackDiagnostics.shared.record("connect failed")
        }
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

    private func apply(_ observation: PlaybackObservation, serial: Int? = nil) {
        if let serial, serial != commandSerial { return }
        PlaybackDiagnostics.shared.record(
            "playerState requested=\(requestedTrackURI ?? "-") reported=\(observation.trackURI) paused=\(observation.isPaused) pos=\(observation.positionMs) dur=\(observation.durationMs)"
        )
        guard let requested = requestedTrackURI else {
            lastObservation = observation
            return
        }
        let accepted = PlaybackReconciler.isAcceptedTrack(
            requestedURI: requested,
            observation: observation,
            trackURIBeforePlay: trackURIBeforePlay,
            acceptedRelinkURI: acceptedRelinkURI,
            alreadyConfirmed: sawPlayingState
        )
        if !accepted {
            if !sawPlayingState {
                lastObservation = observation
            }
            return
        }
        let started = PlaybackReconciler.playbackStarted(
            requestedURI: requested,
            observation: observation,
            trackURIBeforePlay: trackURIBeforePlay,
            acceptedRelinkURI: acceptedRelinkURI
        )
        if started {
            sawPlayingState = true
            commandSettled = true
            if PlaybackReconciler.confirm(requestedURI: requested, observation: observation) == .differentTrack {
                acceptedRelinkURI = observation.trackURI
            }
        }
        let previousPaused = lastObservation?.isPaused == true || expectPaused
        lastObservation = observation
        let inSettle = Date() < settleUntil
        let pausedForUI: Bool
        if expectPaused {
            pausedForUI = true
        } else if inSettle && observation.isPaused {
            pausedForUI = false
        } else {
            pausedForUI = observation.isPaused
        }
        let duration = observation.durationMs > 0 ? observation.durationMs : snapshot.durationMs
        let nowMs = Int(Date().timeIntervalSince1970 * 1000)
        let sampled = observation.sampledAtMs > 0 ? observation : {
            var copy = observation
            copy.sampledAtMs = nowMs
            return copy
        }()
        let live = PlaybackReconciler.displayPositionMs(
            PlaybackObservation(
                trackURI: sampled.trackURI,
                isPaused: pausedForUI,
                positionMs: sampled.positionMs,
                durationMs: duration,
                sampledAtMs: sampled.sampledAtMs
            ),
            previousPaused: previousPaused && !pausedForUI,
            nowMs: nowMs
        )
        let position = live > 0 || observation.durationMs > 0 ? live : snapshot.progressMs
        snapshot = HiddenPlayerLogic.snapshot(
            isPaused: pausedForUI,
            positionMs: max(0, position),
            durationMs: max(0, duration)
        )
        if started, playInFlight, !expectPaused {
            markConfirmed(playEpoch)
        }
    }

    private func waitForPlayCallback(_ callback: Task<Error?, Never>, timeoutSeconds: Double) async -> Error? {
        await withTaskGroup(of: Error?.self) { group in
            group.addTask { await callback.value }
            group.addTask {
                try? await Task.sleep(nanoseconds: UInt64(timeoutSeconds * 1_000_000_000))
                return SpotifyRemoteError.playFailed
            }
            let first = await group.next() ?? SpotifyRemoteError.playFailed
            group.cancelAll()
            return first
        }
    }

    fileprivate func recordAuthFailure(_ detail: String?) {
        let raw = detail?.trimmingCharacters(in: .whitespacesAndNewlines)
        let text = (raw?.isEmpty == false) ? raw! : "unknown"
        PlaybackDiagnostics.shared.record("auth error \(text)")
        lastAuthErrorDetail = text
        lastAuthFailure = SpotifyAuthErrorMapper.classify(text, spotifyInstalled: Self.isSpotifyInstalled())
    }

    private static func authErrorDetail(from url: URL) -> String {
        let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
        if let description = items.first(where: { $0.name == "error_description" })?.value, !description.isEmpty {
            return description
        }
        if let error = items.first(where: { $0.name == "error" })?.value, !error.isEmpty {
            return error
        }
        return url.absoluteString
    }

    private static func isSpotifyInstalled() -> Bool {
        guard let url = URL(string: "spotify:") else { return false }
        // canOpenURL is a UIKit call and this type only runs on the main actor.
        return UIApplication.shared.canOpenURL(url)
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
            self.owner?.recordAuthFailure(error.localizedDescription)
            self.owner?.refreshAuthorizationFlag()
        }
    }

    func sessionManager(manager: SPTSessionManager, didRenew session: SPTSession) {
        Task { @MainActor in
            self.owner?.applyToken(session.accessToken)
        }
    }
}
