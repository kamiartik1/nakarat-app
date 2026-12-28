import XCTest
@testable import Nakarat

@MainActor
final class ScanPlaybackSyncTests: XCTestCase {
    private let trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private let trackB = "11dFghVXANMlKmJXsNCbNl"

    override func setUp() {
        super.setUp()
        AppPreferences.accessToken = "saved-token"
        AppPreferences.demoMode = false
        AppPreferences.onboarded = true
    }

    override func tearDown() {
        AppPreferences.accessToken = nil
        super.tearDown()
    }

    func testSameCardRescanSeeksToStartAndUIMatchesSpotify() async throws {
        let session = try await playingSession()
        try await Task.sleep(nanoseconds: 500_000_000)
        XCTAssertGreaterThan(session.fake.currentPosition(), 200)

        session.model.leavePlayer(to: .scanner)
        session.model.handleScan(url(trackA))
        try await waitUntil(timeout: 4) {
            session.model.screen == .player && session.fake.currentPosition() < 1_500 && session.model.player.progressMs < 2_000
        }

        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackA)")
        XCTAssertLessThan(abs(session.model.player.progressMs - session.fake.currentPosition()), 1_500)
        XCTAssertEqual(session.model.player.durationMs, 208_000)
        XCTAssertTrue(PlaybackDiagnostics.shared.text.contains("scan same track restart"))
    }

    func testDifferentCardScanSwitchesTrackAndDoesNotKeepOldPosition() async throws {
        let session = try await playingSession()
        try await Task.sleep(nanoseconds: 400_000_000)
        session.model.leavePlayer(to: .scanner)
        session.model.handleScan(url(trackB))
        try await waitUntil(timeout: 4) {
            session.fake.currentURI == "spotify:track:\(self.trackB)" && session.model.player.durationMs == 208_000
        }
        XCTAssertLessThan(session.fake.currentPosition(), 2_000)
        XCTAssertLessThan(session.model.player.progressMs, 2_500)
        XCTAssertNil(session.model.error)
    }

    func testOutOfOrderOldTrackCallbackDoesNotConfirmTheNewScan() async throws {
        let session = try await playingSession()
        session.model.leavePlayer(to: .scanner)
        session.fake.emitPreviousTrackFirst = true
        session.model.handleScan(url(trackB))
        try await waitUntil(timeout: 4) { session.fake.currentURI == "spotify:track:\(self.trackB)" && session.model.error == nil }
        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackB)")
        XCTAssertTrue(session.remote.isPlayingRequestedTrack)
        XCTAssertLessThan(session.model.player.progressMs, 3_000)
    }

    func testResumeAnchorsToSpotifyPositionWithoutPauseExtrapolation() async throws {
        let session = try await playingSession()
        try await Task.sleep(nanoseconds: 400_000_000)
        session.model.togglePlay()
        try await waitUntil(timeout: 2) { !session.model.player.isPlaying && session.fake.isPaused }
        let pausedAt = session.fake.currentPosition()
        try await Task.sleep(nanoseconds: 1_200_000_000)
        session.model.togglePlay()
        try await waitUntil(timeout: 2) { session.model.player.isPlaying && !session.fake.isPaused }
        XCTAssertLessThan(abs(session.model.player.progressMs - session.fake.currentPosition()), 800)
        XCTAssertLessThan(abs(session.model.player.progressMs - pausedAt), 1_200)
    }

    func testDroppedPlayCallDoesNotShowAFakeRestart() async throws {
        let session = try await playingSession()
        try await Task.sleep(nanoseconds: 400_000_000)
        let positionBefore = session.fake.currentPosition()
        session.model.leavePlayer(to: .scanner)
        session.fake.dropPlayCalls = true
        session.model.handleScan(url(trackB))
        try await waitUntil(timeout: 12) { session.model.error == .playback }

        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackA)")
        XCTAssertGreaterThanOrEqual(session.fake.currentPosition(), positionBefore)
        XCTAssertEqual(session.model.error, .playback)
        XCTAssertGreaterThan(session.model.player.progressMs, 0)
    }

    private struct Session {
        let fake: FakeSpotifyTransport
        let remote: SpotifyRemote
        let model: AppModel
    }

    private func playingSession() async throws -> Session {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        fake.connect()
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        let model = AppModel(spotify: remote)
        model.demoMode = false
        model.screen = .scanner
        model.handleScan(url(trackA))
        let deadline = Date().addingTimeInterval(6)
        while !(model.screen == .player && model.player.isPlaying && model.player.durationMs == 208_000) && Date() < deadline {
            try await Task.sleep(nanoseconds: 20_000_000)
        }
        return Session(fake: fake, remote: remote, model: model)
    }

    private func url(_ track: String) -> String { "https://open.spotify.com/track/\(track)" }

    private func waitUntil(timeout: TimeInterval, _ predicate: @escaping () -> Bool) async throws {
        let deadline = Date().addingTimeInterval(timeout)
        while !predicate() && Date() < deadline {
            try await Task.sleep(nanoseconds: 20_000_000)
        }
    }
}
