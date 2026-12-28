import AVFoundation
import Combine
import Foundation
import SwiftUI
import UIKit

enum Screen: Equatable {
    case welcome
    case intro
    case rules
    case spotify
    case mode
    case home
    case settings
    case scanner
    case player
}

enum UserFacingError: Equatable {
    case scan
    case network
    case auth
    case premium
    case noDevice
    case playback
    case needSpotify
    case camera
    case spotifyMissing
    case notAllowlisted

    func message(_ copy: Copy) -> String {
        switch self {
        case .scan: return copy.scanError
        case .network: return copy.networkError
        case .auth: return copy.authError
        case .premium: return copy.premiumNeeded
        case .noDevice: return copy.noDevice
        case .playback: return copy.playbackFailed
        case .needSpotify: return copy.needSpotify
        case .camera: return copy.cameraDenied
        case .spotifyMissing: return copy.spotifyMissing
        case .notAllowlisted: return copy.notAllowlisted
        }
    }
}

@MainActor
final class AppModel: ObservableObject {
    @Published var screen: Screen
    @Published var language: AppLanguage
    @Published var gameMode: GameMode
    @Published var demoMode: Bool
    @Published var onboarded: Bool
    @Published var error: UserFacingError?
    @Published var resolving = false
    @Published var scanConfirmed = false
    @Published var lastScanSuccess = false
    @Published var torchOn = false
    @Published var privacyOpen = false
    @Published var diagnosticsOpen = false
    @Published var rulesBrowserPresented = false
    @Published var lastOpenedRulesURL: URL?
    private(set) var rulesBrowseActive = false
    @Published var player = HiddenPlaybackSnapshot.idle
    @Published var cameraDenied = false

    let spotify: SpotifyRemote
    let debouncer = ScanDebouncer()
    private let resolver: ShortUrlResolving
    private var previewTask: Task<Void, Never>?
    private var demoTask: Task<Void, Never>?
    private var cancellables: Set<AnyCancellable> = []
    private var previewStartedAt: Date?
    private var progressAnchorMs = 0
    private var progressAnchorDate = Date()
    private var progressTask: Task<Void, Never>?
    private var playRequestID = 0
    private var playTask: Task<Void, Never>?
    private var playNowInFlight = false

    var copy: Copy { Copy.of(language) }
    var connected: Bool { spotify.isAuthorized || spotify.hasAccessToken }

    static func makeForLaunch() -> AppModel {
        guard UITestLaunch.isEnabled else { return AppModel() }
        AppPreferences.onboarded = true
        AppPreferences.demoMode = false
        AppPreferences.afterAuth = false
        AppPreferences.accessToken = "uitest-token"
        let fake = UITestSpotifyTransport.shared
        fake.accessToken = "uitest-token"
        fake.isKilled = false
        let remote = SpotifyRemote(transport: fake, accessToken: "uitest-token")
        fake.connect()
        let model = AppModel(spotify: remote)
        model.demoMode = false
        model.screen = .home
        return model
    }

    init(resolver: ShortUrlResolving = ShortUrlResolver(), spotify: SpotifyRemote? = nil) {
        self.resolver = resolver
        self.spotify = spotify ?? SpotifyRemote()
        language = AppPreferences.language
        gameMode = AppPreferences.gameMode
        demoMode = AppPreferences.demoMode
        onboarded = AppPreferences.onboarded
        let resumeAfterAuth = AppPreferences.afterAuth
        AppPreferences.afterAuth = false
        if resumeAfterAuth && !AppPreferences.onboarded {
            screen = .mode
        } else {
            screen = AppPreferences.onboarded ? .home : .welcome
        }

        self.spotify.objectWillChange.sink { [weak self] _ in
            self?.objectWillChange.send()
        }.store(in: &cancellables)

        self.spotify.$snapshot.sink { [weak self] snapshot in
            guard let self, !self.demoMode, self.screen == .player else { return }
            self.adoptPlaybackSnapshot(snapshot)
        }.store(in: &cancellables)

        self.spotify.$isAuthorized.sink { [weak self] authorized in
            guard let self, authorized, self.screen == .spotify else { return }
            self.demoMode = false
            AppPreferences.demoMode = false
            self.screen = .mode
        }.store(in: &cancellables)

        self.spotify.$lastAuthFailure.sink { [weak self] failure in
            guard let self, let failure, self.screen == .spotify || self.screen == .settings else { return }
            self.error = Self.mapAuthFailure(failure)
        }.store(in: &cancellables)
    }

    func setLanguage(_ language: AppLanguage) {
        self.language = language
        AppPreferences.language = language
    }

    func setGameMode(_ mode: GameMode) {
        gameMode = mode
        AppPreferences.gameMode = mode
    }

    func completeOnboarding() {
        onboarded = true
        AppPreferences.onboarded = true
        screen = .home
        error = nil
    }

    func connectSpotify() {
        error = nil
        demoMode = false
        AppPreferences.demoMode = false
        spotify.authorizeForConnect()
        if let failure = spotify.lastAuthFailure {
            error = Self.mapAuthFailure(failure)
        }
    }

    func openSpotifyStore() {
        guard let url = URL(string: "https://apps.apple.com/app/spotify-music-and-podcasts/id324684580") else { return }
        // AppModel is main-actor isolated, so this UIKit open stays on the main thread.
        UIApplication.shared.open(url)
    }

    func skipSpotify() {
        demoMode = true
        AppPreferences.demoMode = true
        screen = .mode
    }

    func disconnectSpotify() {
        spotify.disconnectUser()
        demoMode = false
        AppPreferences.demoMode = false
    }

    func handleOpenURL(_ url: URL) {
        spotify.handleOpenURL(url)
        if spotify.isAuthorized, screen == .spotify {
            screen = .mode
        }
    }

    func openDetailedRules() {
        lastOpenedRulesURL = DetailedRules.url
        rulesBrowseActive = true
        spotify.holdConnectionForRules(true)
        if UITestLaunch.isEnabled { return }
        rulesBrowserPresented = true
    }

    func rulesBrowserDismissed() {
        rulesBrowserPresented = false
        rulesBrowseActive = false
        spotify.holdConnectionForRules(false)
        if screen == .player {
            resyncHiddenPlayer()
        }
    }

    func scenePhaseChanged(_ phase: ScenePhase) {
        switch phase {
        case .active:
            spotify.appBecameActive()
            resyncHiddenPlayer()
        case .background:
            if rulesBrowseActive { return }
            spotify.appWentBackground()
            progressTask?.cancel()
        default:
            break
        }
    }

    func openScanner() {
        clearError(reason: "scanner opened")
        refreshCameraPermission()
        screen = .scanner
        debouncer.reset()
    }

    /// Şimdi Oyna returns to the hidden player when Spotify still has a loaded track.
    /// Otherwise it opens the camera. This never plays, pauses, seeks, or reloads.
    func playNow() async {
        guard !playNowInFlight else { return }
        playNowInFlight = true
        defer { playNowInFlight = false }

        if demoMode {
            PlaybackDiagnostics.shared.record("play now route=scanner reason=demo")
            openScanner()
            return
        }

        let reading = await spotify.readLivePlayback()
        PlaybackDiagnostics.shared.record(PlayNowRouting.logLine(reading))
        if PlayNowRouting.route(reading) == .player {
            resumeHiddenPlayer(reading)
        } else {
            openScanner()
        }
    }

    private func resumeHiddenPlayer(_ reading: LivePlaybackReading) {
        clearError(reason: "returned to loaded track")
        player = HiddenPlaybackSnapshot(
            isPlaying: !reading.isPaused,
            progressMs: max(0, reading.positionMs),
            durationMs: max(0, reading.durationMs)
        )
        progressAnchorMs = player.progressMs
        progressAnchorDate = Date()
        screen = .player
        if player.isPlaying {
            startProgressTicker()
            armPreviewStop()
        } else {
            progressTask?.cancel()
        }
    }

    func refreshCameraPermission() {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized, .notDetermined:
            cameraDenied = false
        case .denied, .restricted:
            cameraDenied = true
        @unknown default:
            cameraDenied = true
        }
    }

    func cameraAuthorizationChanged(_ granted: Bool) {
        cameraDenied = !granted
    }

    func handleScan(_ raw: String) {
        guard screen == .scanner else { return }
        guard debouncer.tryAcquire(raw) else { return }
        playRequestID += 1
        let requestID = playRequestID
        playTask?.cancel()
        playTask = Task { await resolveAndPlay(raw, requestID: requestID) }
    }

    func togglePlay() {
        error = nil
        if demoMode {
            player.isPlaying.toggle()
            if player.isPlaying {
                startDemoLoop()
                armPreviewStop()
            } else {
                demoTask?.cancel()
                previewTask?.cancel()
            }
            return
        }
        Task {
            do {
                if player.isPlaying {
                    await spotify.pause()
                    player.isPlaying = spotify.snapshot.isPlaying
                    if player.isPlaying {
                        startProgressTicker()
                    } else {
                        progressTask?.cancel()
                        previewTask?.cancel()
                    }
                } else {
                    try await spotify.resume()
                    // Anchor to Spotify's reported position. Do not keep extrapolating from the pause.
                    adoptPlaybackSnapshot(spotify.snapshot)
                    if player.isPlaying {
                        armPreviewStop()
                    }
                }
            } catch {
                if spotify.isPlaybackConfirmed || spotify.snapshot.isPlaying {
                    self.clearError(reason: "playing state after pause or resume")
                    return
                }
                self.showError(map(error), reason: "pause or resume failed")
            }
        }
    }

    func restart() {
        error = nil
        player.progressMs = 0
        progressAnchorMs = 0
        progressAnchorDate = Date()
        if demoMode {
            player.isPlaying = true
            startDemoLoop()
            armPreviewStop()
            return
        }
        Task {
            do {
                try await spotify.restart()
                player.isPlaying = true
                startProgressTicker()
                armPreviewStop()
            } catch {
                if spotify.isPlaybackConfirmed || spotify.snapshot.isPlaying {
                    self.clearError(reason: "playing state after restart")
                    return
                }
                self.showError(map(error), reason: "restart failed")
            }
        }
    }

    func resyncHiddenPlayer() {
        guard screen == .player, !demoMode else { return }
        progressAnchorMs = player.progressMs
        progressAnchorDate = Date()
        spotify.refreshSnapshot()
        if player.isPlaying {
            startProgressTicker()
        }
        clearPlaybackErrorIfConfirmed()
    }

    func leavePlayer(to next: Screen) {
        playRequestID += 1
        playTask?.cancel()
        playTask = nil
        previewTask?.cancel()
        demoTask?.cancel()
        progressTask?.cancel()
        previewStartedAt = nil
        spotify.cancelPlayWork()
        player = .idle
        screen = next
        clearError(reason: next == .scanner ? "scanner opened" : "left player")
        if next == .scanner {
            debouncer.reset()
        }
    }

    private func resolveAndPlay(_ raw: String, requestID: Int) async {
        resolving = true
        scanConfirmed = false
        error = nil
        defer {
            resolving = false
            scanConfirmed = false
        }

        let parsed = QrTrackParser.parsePayload(raw)
        let trackId: String?
        switch parsed {
        case .spotify(let id):
            trackId = id
        case .shortLink(let url):
            do {
                trackId = try await resolver.resolveToTrackId(url)
            } catch {
                guard requestID == playRequestID else { return }
                self.error = .scan
                debouncer.release()
                return
            }
        case .unknown:
            trackId = nil
        }

        guard requestID == playRequestID else { return }
        guard let trackId else {
            error = .scan
            debouncer.release()
            return
        }

        guard requestID == playRequestID, screen == .scanner else { return }
        PlaybackDiagnostics.shared.record("scan scanned=\(trackId) requested=spotify:track:\(trackId)")
        scanConfirmed = true
        lastScanSuccess = true
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        if demoMode {
            player = HiddenPlaybackSnapshot(isPlaying: true, progressMs: 0, durationMs: HiddenPlayerLogic.demoDurationMs)
        } else {
            player = spotify.snapshot
        }
        // Start the song immediately. The scanner checkmark runs in parallel and does not delay play.
        let playback = Task { () -> Error? in
            if self.demoMode { return nil }
            do {
                try await self.spotify.play(trackId: trackId)
                return nil
            } catch {
                return error
            }
        }
        try? await Task.sleep(nanoseconds: VinylSpin.scanSuccessNanoseconds)
        guard requestID == playRequestID, screen == .scanner else {
            playback.cancel()
            return
        }
        screen = .player
        scanConfirmed = false

        if demoMode {
            startDemoLoop()
            armPreviewStop()
            return
        }

        if !connected {
            // First scan can still wake Spotify through App Remote.
        }

        do {
            if let playError = await playback.value {
                throw playError
            }
            guard requestID == playRequestID, screen == .player else { return }
            adoptPlaybackSnapshot(spotify.snapshot)
            error = nil
            armPreviewStop()
        } catch {
            guard requestID == playRequestID, screen == .player else { return }
            // The play callback can fail after Spotify has already started the card.
            let alreadyConfirmed = spotify.isPlaybackConfirmed
            let confirmedLater = await spotify.confirmRequestedTrackPlaying(trackId)
            if alreadyConfirmed || confirmedLater {
                guard requestID == playRequestID, screen == .player else { return }
                adoptPlaybackSnapshot(
                    spotify.snapshot.durationMs > 0
                        ? spotify.snapshot
                        : HiddenPlaybackSnapshot(isPlaying: true, progressMs: player.progressMs, durationMs: player.durationMs)
                )
                self.error = nil
                armPreviewStop()
                return
            }
            // A newer scan, or a play that player state already confirmed, must not show this failure.
            guard requestID == playRequestID, screen == .player, !spotify.isPlaybackConfirmed else {
                if requestID == playRequestID, screen == .player { self.error = nil }
                return
            }
            player.isPlaying = false
            progressTask?.cancel()
            self.showError(map(error), reason: "play callback failed and no playing state arrived")
        }
    }

    private func playbackAlreadyConfirmed() -> Bool {
        spotify.isPlaybackConfirmed
    }

    private func adoptPlaybackSnapshot(_ incoming: HiddenPlaybackSnapshot) {
        var snapshot = incoming
        if snapshot.durationMs == 0, player.durationMs > 0 {
            snapshot.durationMs = player.durationMs
            if snapshot.progressMs == 0 {
                snapshot.progressMs = player.progressMs
            }
        }
        progressAnchorMs = snapshot.progressMs
        progressAnchorDate = Date()
        player = snapshot
        if snapshot.isPlaying {
            startProgressTicker()
        } else {
            progressTask?.cancel()
        }
        clearPlaybackErrorIfConfirmed()
    }

    private func clearPlaybackErrorIfConfirmed() {
        guard player.isPlaying || spotify.snapshot.isPlaying else { return }
        if error == .playback || error == .noDevice {
            clearError(reason: "playing state")
        }
    }

    private func showError(_ error: UserFacingError, reason: String) {
        self.error = error
        PlaybackDiagnostics.shared.record("error banner \(reason)")
    }

    private func clearError(reason: String) {
        if error != nil {
            PlaybackDiagnostics.shared.record("error banner cleared: \(reason)")
        }
        error = nil
    }

    private func startProgressTicker() {
        progressTask?.cancel()
        progressTask = Task { [weak self] in
            var ticks = 0
            while let self, !Task.isCancelled, self.player.isPlaying, self.screen == .player {
                try? await Task.sleep(nanoseconds: 250_000_000)
                guard !Task.isCancelled, self.player.isPlaying else { return }
                ticks += 1
                if ticks % 4 == 0 {
                    self.spotify.refreshSnapshot()
                }
                let elapsed = Int(Date().timeIntervalSince(self.progressAnchorDate) * 1000)
                self.player.progressMs = HiddenPlayerLogic.interpolatedProgress(
                    anchorMs: self.progressAnchorMs,
                    elapsedMs: elapsed,
                    isPlaying: true,
                    durationMs: self.player.durationMs
                )
            }
        }
    }

    private func startDemoLoop() {
        demoTask?.cancel()
        demoTask = Task { [weak self] in
            while let self, !Task.isCancelled, self.player.isPlaying {
                try? await Task.sleep(nanoseconds: 500_000_000)
                self.player.progressMs = HiddenPlayerLogic.tickDemo(
                    progressMs: self.player.progressMs,
                    durationMs: self.player.durationMs
                )
            }
        }
    }

    private func armPreviewStop() {
        previewTask?.cancel()
        previewStartedAt = Date()
        guard gameMode == .preview else { return }
        previewTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(HiddenPlayerLogic.previewLimitMs) * 1_000_000)
            guard let self, !Task.isCancelled, self.screen == .player else { return }
            if !self.demoMode {
                await self.spotify.pause(ifSerial: self.spotify.playbackSerial, source: "preview timer")
            }
            guard self.screen == .player else { return }
            self.player.isPlaying = false
            self.demoTask?.cancel()
        }
    }

    private func map(_ error: Error) -> UserFacingError {
        if let remote = error as? SpotifyRemoteError {
            switch remote {
            case .notInstalled: return .spotifyMissing
            case .authFailed: return .auth
            case .notConnected: return .noDevice
            case .premiumRequired: return .premium
            case .playFailed, .cancelled: return .playback
            }
        }
        return .playback
    }

    private static func mapAuthFailure(_ failure: SpotifyAuthFailure) -> UserFacingError {
        switch failure {
        case .notAllowlisted: return .notAllowlisted
        case .premiumRequired: return .premium
        case .spotifyMissing: return .spotifyMissing
        case .generic: return .auth
        }
    }
}
