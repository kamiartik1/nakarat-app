import AVFoundation
import Combine
import Foundation
import SwiftUI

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
    @Published var torchOn = false
    @Published var privacyOpen = false
    @Published var player = HiddenPlaybackSnapshot.idle
    @Published var cameraDenied = false

    let spotify: SpotifyRemote
    let debouncer = ScanDebouncer()
    private let resolver: ShortUrlResolving
    private var previewTask: Task<Void, Never>?
    private var demoTask: Task<Void, Never>?
    private var cancellables: Set<AnyCancellable> = []
    private var previewStartedAt: Date?

    var copy: Copy { Copy.of(language) }
    var connected: Bool { spotify.isAuthorized || spotify.hasAccessToken }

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
            self.player = snapshot
            if snapshot.isPlaying, self.spotify.isPlayingRequestedTrack, self.error == .playback {
                self.error = nil
            }
        }.store(in: &cancellables)

        self.spotify.$isAuthorized.sink { [weak self] authorized in
            guard let self, authorized, self.screen == .spotify else { return }
            self.demoMode = false
            AppPreferences.demoMode = false
            self.screen = .mode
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

    func scenePhaseChanged(_ phase: ScenePhase) {
        switch phase {
        case .active:
            spotify.appBecameActive()
        case .background:
            spotify.appWentBackground()
        default:
            break
        }
    }

    func openScanner() {
        error = nil
        refreshCameraPermission()
        screen = .scanner
        debouncer.reset()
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
        Task { await resolveAndPlay(raw) }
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
                    player.isPlaying = false
                    previewTask?.cancel()
                } else {
                    try await spotify.resume()
                    player.isPlaying = true
                    armPreviewStop()
                }
            } catch {
                self.error = map(error)
            }
        }
    }

    func restart() {
        error = nil
        player.progressMs = 0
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
                armPreviewStop()
            } catch {
                self.error = map(error)
            }
        }
    }

    func leavePlayer(to next: Screen) {
        previewTask?.cancel()
        demoTask?.cancel()
        previewStartedAt = nil
        if !demoMode {
            Task { await spotify.pause() }
        }
        player = .idle
        screen = next
        if next == .scanner {
            debouncer.reset()
        }
    }

    private func resolveAndPlay(_ raw: String) async {
        resolving = true
        error = nil
        defer { resolving = false }

        let parsed = QrTrackParser.parsePayload(raw)
        let trackId: String?
        switch parsed {
        case .spotify(let id):
            trackId = id
        case .shortLink(let url):
            do {
                trackId = try await resolver.resolveToTrackId(url)
            } catch {
                self.error = .scan
                debouncer.release()
                return
            }
        case .unknown:
            trackId = nil
        }

        guard let trackId else {
            error = .scan
            debouncer.release()
            return
        }

        player = HiddenPlaybackSnapshot(isPlaying: true, progressMs: 0, durationMs: demoMode ? HiddenPlayerLogic.demoDurationMs : 0)
        screen = .player

        if demoMode {
            startDemoLoop()
            armPreviewStop()
            return
        }

        if !connected {
            // First scan can still wake Spotify through App Remote.
        }

        do {
            try await spotify.play(trackId: trackId)
            player.isPlaying = true
            armPreviewStop()
        } catch {
            // The play callback can fail after Spotify has already started the card.
            if await spotify.confirmRequestedTrackPlaying(trackId) {
                player = spotify.snapshot.isPlaying ? spotify.snapshot : HiddenPlaybackSnapshot(
                    isPlaying: true,
                    progressMs: player.progressMs,
                    durationMs: player.durationMs
                )
                self.error = nil
                armPreviewStop()
                return
            }
            player.isPlaying = false
            self.error = map(error)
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
            guard let self, !Task.isCancelled else { return }
            if !self.demoMode {
                await self.spotify.pause()
            }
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
}
