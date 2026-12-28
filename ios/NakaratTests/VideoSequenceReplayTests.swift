import XCTest
@testable import Nakarat

/// Replays the v1.0.10 screen-recording sequence against a fake Spotify
/// that delays player state and delivers the previous track first.
@MainActor
final class VideoSequenceReplayTests: XCTestCase {
    private let trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private let trackB = "11dFghVXANMlKmJXsNCbNl"
    private let trackC = "7ouMYWpwJ422jRcDASZB7P"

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

    func testVideoSequenceReplayKeepsPlayerSyncedWithSpotify() async throws {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        fake.statePublishDelayNanoseconds = 60_000_000
        fake.emitPreviousTrackFirst = true
        fake.durationDelayNanoseconds = 200_000_000
        fake.connect()
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        let model = AppModel(spotify: remote)
        model.demoMode = false
        model.screen = .scanner

        model.handleScan(url(trackA))
        try await waitUntil(timeout: 4) { model.scanConfirmed }
        XCTAssertTrue(model.scanConfirmed, "scan success check")
        try await waitUntil(timeout: 5) {
            model.screen == .player && fake.currentURI == "spotify:track:\(self.trackA)" && model.player.isPlaying
        }
        try await waitUntil(timeout: 2) { model.player.durationMs == 208_000 }
        XCTAssertEqual(model.player.durationMs, 208_000, "duration shown from player state")
        XCTAssertTrue(model.player.isPlaying, "vinyl spins only while playing")

        fake.jumpPlayback(toMs: 17_000)
        try await waitUntil(timeout: 2) { model.player.progressMs >= 16_500 }
        model.togglePlay()
        try await waitUntil(timeout: 2) { !model.player.isPlaying && fake.isPaused }
        let pausedAt = model.player.progressMs
        XCTAssertGreaterThanOrEqual(pausedAt, 16_500)
        XCTAssertLessThan(pausedAt, 19_000)
        XCTAssertFalse(model.player.isPlaying, "vinyl holds while paused")

        model.togglePlay()
        try await waitUntil(timeout: 2) { model.player.isPlaying && !fake.isPaused }
        XCTAssertLessThan(abs(model.player.progressMs - pausedAt), 1_200, "resume stays at 0:17")
        XCTAssertLessThan(abs(model.player.progressMs - fake.currentPosition()), 1_000)

        model.leavePlayer(to: .scanner)
        model.handleScan(url(trackA))
        try await waitUntil(timeout: 4) { model.scanConfirmed }
        try await waitUntil(timeout: 5) {
            model.screen == .player
                && fake.currentURI == "spotify:track:\(self.trackA)"
                && fake.currentPosition() < 1_500
                && model.player.progressMs < 2_000
        }
        XCTAssertLessThan(abs(model.player.progressMs - fake.currentPosition()), 1_200, "same card restarts in sync")
        XCTAssertEqual(model.player.durationMs, 208_000)

        model.leavePlayer(to: .scanner)
        model.handleScan(url(trackB))
        try await waitUntil(timeout: 5) {
            model.screen == .player
                && fake.currentURI == "spotify:track:\(self.trackB)"
                && model.player.durationMs == 208_000
                && model.error == nil
        }
        XCTAssertEqual(fake.currentURI, "spotify:track:\(trackB)")
        XCTAssertLessThan(fake.currentPosition(), 2_000)
        XCTAssertLessThan(model.player.progressMs, 2_500)
        XCTAssertEqual(model.player.durationMs, 208_000)

        model.togglePlay()
        try await waitUntil(timeout: 2) { !model.player.isPlaying && fake.isPaused }
        let pausedB = model.player.progressMs
        model.togglePlay()
        try await waitUntil(timeout: 2) { model.player.isPlaying && !fake.isPaused }
        XCTAssertLessThan(abs(model.player.progressMs - pausedB), 1_200)

        model.leavePlayer(to: .scanner)
        model.handleScan(url(trackC))
        try await waitUntil(timeout: 5) {
            model.screen == .player && fake.currentURI == "spotify:track:\(self.trackC)" && model.error == nil
        }
        XCTAssertEqual(fake.currentURI, "spotify:track:\(trackC)")
        XCTAssertNotEqual(fake.currentURI, "spotify:track:\(trackA)")
        XCTAssertTrue(remote.isPlayingRequestedTrack)
        XCTAssertLessThan(model.player.progressMs, 2_500)
        XCTAssertTrue(model.player.isPlaying)
    }

    private func url(_ track: String) -> String { "https://open.spotify.com/track/\(track)" }

    private func waitUntil(timeout: TimeInterval, _ predicate: @escaping () -> Bool) async throws {
        let deadline = Date().addingTimeInterval(timeout)
        while !predicate() && Date() < deadline {
            try await Task.sleep(nanoseconds: 20_000_000)
        }
    }
}
