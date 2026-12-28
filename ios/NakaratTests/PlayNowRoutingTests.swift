import XCTest
@testable import Nakarat

@MainActor
final class PlayNowRoutingTests: XCTestCase {
    private let trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private let trackB = "11dFghVXANMlKmJXsNCbNl"

    override func setUp() {
        super.setUp()
        AppPreferences.accessToken = "saved-token"
        AppPreferences.demoMode = false
        AppPreferences.onboarded = true
        AppPreferences.afterAuth = false
    }

    override func tearDown() {
        AppPreferences.accessToken = nil
        super.tearDown()
    }

    func testRoutingDecisionUsesLivePlayerState() {
        XCTAssertEqual(PlayNowRouting.route(.disconnected), .scanner)
        XCTAssertEqual(
            PlayNowRouting.route(LivePlaybackReading(connected: true, trackURI: "", isPaused: true, positionMs: 0, durationMs: 0)),
            .scanner
        )
        XCTAssertEqual(
            PlayNowRouting.route(LivePlaybackReading(connected: true, trackURI: "spotify:track:\(trackA)", isPaused: false, positionMs: 12_000, durationMs: 208_000)),
            .player
        )
        XCTAssertEqual(
            PlayNowRouting.route(LivePlaybackReading(connected: true, trackURI: "spotify:track:\(trackA)", isPaused: true, positionMs: 12_000, durationMs: 208_000)),
            .player
        )
        XCTAssertEqual(
            PlayNowRouting.route(LivePlaybackReading(connected: true, trackURI: "spotify:track:\(trackA)", isPaused: true, positionMs: 208_000, durationMs: 208_000)),
            .scanner
        )
        XCTAssertTrue(PlayNowRouting.logLine(LivePlaybackReading(connected: true, trackURI: "spotify:track:\(trackA)", isPaused: false, positionMs: 4_000, durationMs: 208_000)).contains("route=player"))
    }

    func testPlayThenCloseThenPlayNowReturnsToPlayerWithoutRestarting() async throws {
        let session = try await playingSession()
        try await Task.sleep(nanoseconds: 400_000_000)
        let playsBefore = session.fake.playURIs.count
        let progressBefore = session.fake.currentPosition()
        session.model.leavePlayer(to: .home)
        XCTAssertEqual(session.model.screen, .home)
        XCTAssertFalse(session.fake.isPaused)

        await session.model.playNow()

        XCTAssertEqual(session.model.screen, .player)
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertEqual(session.fake.playURIs.count, playsBefore)
        XCTAssertGreaterThanOrEqual(session.model.player.progressMs, progressBefore)
        XCTAssertFalse(session.fake.isPaused)
        XCTAssertTrue(PlaybackDiagnostics.shared.text.contains("play now route=player"))
    }

    func testPauseThenCloseThenPlayNowKeepsPausedPositionAndCanResume() async throws {
        let session = try await playingSession()
        session.model.togglePlay()
        try await waitUntil(timeout: 2) { session.fake.isPaused && !session.model.player.isPlaying }
        let pausedAt = session.fake.currentPosition()
        let playsBefore = session.fake.playURIs.count
        session.model.leavePlayer(to: .home)

        await session.model.playNow()

        XCTAssertEqual(session.model.screen, .player)
        XCTAssertFalse(session.model.player.isPlaying)
        XCTAssertEqual(session.model.player.progressMs, pausedAt)
        XCTAssertEqual(session.fake.playURIs.count, playsBefore)
        XCTAssertTrue(session.fake.isPaused)

        session.model.togglePlay()
        try await waitUntil(timeout: 2) { session.model.player.isPlaying && !session.fake.isPaused }
        XCTAssertEqual(session.fake.playURIs.count, playsBefore)
        XCTAssertGreaterThanOrEqual(session.fake.currentPosition(), pausedAt)
    }

    func testFinishedTrackOpensTheScanner() async throws {
        let session = try await playingSession()
        session.fake.finishTrack()
        session.model.leavePlayer(to: .home)

        await session.model.playNow()

        XCTAssertEqual(session.model.screen, .scanner)
        XCTAssertTrue(PlaybackDiagnostics.shared.text.contains("reason=finished"))
    }

    func testScanNextFromResumedPlayerPlaysTheNewSong() async throws {
        let session = try await playingSession()
        session.model.leavePlayer(to: .home)
        await session.model.playNow()
        XCTAssertEqual(session.model.screen, .player)

        session.model.leavePlayer(to: .scanner)
        session.model.debouncer.reset()
        session.model.handleScan("https://open.spotify.com/track/\(trackB)")
        try await waitUntil(timeout: 4) {
            session.model.screen == .player && session.fake.currentURI == "spotify:track:\(self.trackB)" && !session.fake.isPaused
        }
        XCTAssertEqual(session.fake.playURIs.last, "spotify:track:\(trackB)")
        XCTAssertLessThan(session.fake.currentPosition(), 2_000)
    }

    func testBackgroundAndForegroundStillReturnsToTheLoadedPlayer() async throws {
        let session = try await playingSession()
        session.model.leavePlayer(to: .home)
        session.model.scenePhaseChanged(.background)
        XCTAssertFalse(session.fake.isConnected)
        session.model.scenePhaseChanged(.active)
        try await waitUntil(timeout: 2) { session.fake.isConnected }

        await session.model.playNow()

        XCTAssertEqual(session.model.screen, .player)
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertEqual(session.fake.playURIs.count, 1)
    }

    func testFreshStartOpensTheScanner() async throws {
        let session = makeSession()
        session.fake.connect()
        try await waitUntil(timeout: 2) { session.fake.isConnected }
        session.model.screen = .home

        await session.model.playNow()

        XCTAssertEqual(session.model.screen, .scanner)
    }

    private struct Session {
        let fake: FakeSpotifyTransport
        let model: AppModel
    }

    private func makeSession() -> Session {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        let model = AppModel(spotify: remote)
        model.demoMode = false
        model.screen = .home
        return Session(fake: fake, model: model)
    }

    private func playingSession() async throws -> Session {
        let session = makeSession()
        session.fake.connect()
        try await waitUntil(timeout: 2) { session.fake.isConnected }
        session.model.screen = .scanner
        session.model.handleScan("https://open.spotify.com/track/\(trackA)")
        try await waitUntil(timeout: 4) {
            session.model.screen == .player && session.model.player.isPlaying && !session.fake.isPaused
        }
        return session
    }

    private func waitUntil(timeout: TimeInterval, _ predicate: @escaping () -> Bool) async throws {
        let deadline = Date().addingTimeInterval(timeout)
        while !predicate() && Date() < deadline {
            try await Task.sleep(nanoseconds: 20_000_000)
        }
    }
}
