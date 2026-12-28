import Foundation

enum UITestLaunch {
    static var isEnabled: Bool {
        ProcessInfo.processInfo.arguments.contains("-ui-testing")
    }
}

enum AppVersionLabel {
    static var text: String {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0.13"
        let build = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "10"
        return "v\(version) (build \(build))"
    }
}

/// Fake App Remote used only when the app is launched with `-ui-testing`.
@MainActor
final class UITestSpotifyTransport: SpotifyTransport {
    static let shared = UITestSpotifyTransport()

    var isConnected = false
    var accessToken: String?

    var onConnected: (() -> Void)?
    var onConnectFailed: (() -> Void)?
    var onDisconnected: (() -> Void)?
    var onPlayerState: ((PlaybackObservation) -> Void)?

    var isKilled = false
    private(set) var currentURI: String?
    private(set) var isPaused = true
    private(set) var playURIs: [String] = []
    private var subscribed = false
    private var positionAnchorMs = 0
    private var positionAnchorAt = Date()
    private let durationMs = 208_000

    func connect() {
        if isKilled {
            isConnected = false
            onConnectFailed?()
            return
        }
        isConnected = true
        subscribed = false
        onConnected?()
        publishState()
    }

    func disconnect() {
        freezePosition()
        isConnected = false
        subscribed = false
        onDisconnected?()
    }

    func authorizeAndPlayURI(_ uri: String) async -> Bool {
        isKilled = false
        if accessToken == nil { accessToken = "uitest-token" }
        startTrack(uri)
        publishState()
        return true
    }

    func play(uri: String) async -> Error? {
        playURIs.append(uri)
        startTrack(uri)
        publishState()
        return nil
    }

    func pause() async {
        freezePosition()
        isPaused = true
        publishState()
    }

    func resume() async throws {
        isPaused = false
        positionAnchorAt = Date()
        publishState()
    }

    func seekToStart() async throws {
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
        publishState()
    }

    func accessToken(from url: URL) -> String? { nil }

    func authorizationFailed(from url: URL) -> Bool { false }

    func jumpPlayback(toMs positionMs: Int) {
        positionAnchorMs = max(0, positionMs)
        positionAnchorAt = Date()
        publishState()
    }

    func finishTrack() {
        positionAnchorMs = durationMs
        isPaused = true
        publishState()
    }

    private func observation() -> PlaybackObservation? {
        guard let currentURI else { return nil }
        return PlaybackObservation(
            trackURI: currentURI,
            isPaused: isPaused,
            positionMs: currentPosition(),
            durationMs: durationMs
        )
    }

    private func currentPosition() -> Int {
        if isPaused { return max(0, positionAnchorMs) }
        let elapsed = Int(Date().timeIntervalSince(positionAnchorAt) * 1000)
        return min(durationMs, max(0, positionAnchorMs + elapsed))
    }

    private func startTrack(_ uri: String) {
        positionAnchorMs = 0
        currentURI = uri
        isPaused = false
        positionAnchorAt = Date()
    }

    private func freezePosition() {
        positionAnchorMs = currentPosition()
    }

    private func publishState() {
        guard let observation = observation() else { return }
        onPlayerState?(observation)
    }
}
