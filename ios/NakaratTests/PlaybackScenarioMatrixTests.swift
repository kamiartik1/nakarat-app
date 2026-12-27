import XCTest
@testable import Nakarat

/// Exhaustive scan-to-play scenarios against a fake App Remote.
@MainActor
final class PlaybackScenarioMatrixTests: XCTestCase {
    private let trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private let trackB = "11dFghVXANMlKmJXsNCbNl"
    private let trackC = "7ouMYWpwJ422jRcDASZB7P"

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

    func testColdStartWithSpotifyKilledWakesAndPlays() async throws {
        let session = makeSession(killed: true)
        session.model.screen = .scanner
        session.model.handleScan(url(trackA))
        try await waitUntilPlaying(session)

        XCTAssertEqual(session.fake.authorizeURIs, ["spotify:track:\(trackA)"])
        XCTAssertEqual(session.fake.playURIs.last, "spotify:track:\(trackA)")
        XCTAssertFalse(session.fake.isPaused)
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertNil(session.model.error)
        XCTAssertEqual(session.model.screen, .player)
    }

    func testWarmStartPlaysWithoutWakingSpotify() async throws {
        let session = makeSession(killed: false)
        session.fake.connect()
        try await waitUntilConnected(session.fake)
        session.model.screen = .scanner
        session.model.handleScan(url(trackA))
        try await waitUntilPlaying(session)

        XCTAssertTrue(session.fake.authorizeURIs.isEmpty)
        XCTAssertEqual(session.fake.playURIs, ["spotify:track:\(trackA)"])
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertNil(session.model.error)
    }

    func testScanStartsPlaybackWithNoExtraAction() async throws {
        let session = makeSession(killed: false)
        session.fake.connect()
        try await waitUntilConnected(session.fake)
        session.model.screen = .scanner
        session.model.handleScan(url(trackA))
        try await waitUntilPlaying(session)

        XCTAssertEqual(session.model.screen, .player)
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackA)")
        XCTAssertFalse(session.fake.isPaused)
    }

    func testPauseStopsPlaybackAndProgress() async throws {
        let session = try await playingSession()
        let before = session.model.player.progressMs
        session.model.togglePlay()
        try await waitUntil(timeout: 2) { !session.model.player.isPlaying && session.fake.isPaused }

        XCTAssertFalse(session.model.player.isPlaying)
        XCTAssertTrue(session.fake.isPaused)
        XCTAssertGreaterThanOrEqual(session.fake.pauseCount, 1)
        let pausedAt = session.model.player.progressMs
        try await Task.sleep(nanoseconds: 700_000_000)
        XCTAssertEqual(session.model.player.progressMs, pausedAt)
        XCTAssertGreaterThanOrEqual(pausedAt, before)
        XCTAssertNil(session.model.error)
    }

    func testResumeContinuesPlaybackAndProgress() async throws {
        let session = try await playingSession()
        session.model.togglePlay()
        try await waitUntil(timeout: 2) { !session.model.player.isPlaying }
        let pausedAt = session.model.player.progressMs

        session.model.togglePlay()
        try await waitUntil(timeout: 2) { session.model.player.isPlaying && !session.fake.isPaused }
        try await Task.sleep(nanoseconds: 700_000_000)

        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertFalse(session.fake.isPaused)
        XCTAssertGreaterThanOrEqual(session.fake.resumeCount, 1)
        XCTAssertGreaterThan(session.model.player.progressMs, pausedAt)
    }

    func testPauseThenScanNewCardPlaysTheNewTrack() async throws {
        let session = try await playingSession()
        session.model.togglePlay()
        try await waitUntil(timeout: 2) { session.fake.isPaused }

        session.model.leavePlayer(to: .scanner)
        session.model.handleScan(url(trackB))
        try await waitUntilPlaying(session, track: trackB)

        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackB)")
        XCTAssertFalse(session.fake.isPaused)
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertEqual(session.fake.playURIs.last, "spotify:track:\(trackB)")
        XCTAssertNil(session.model.error)
    }

    func testRapidDoubleScanKeepsTheFirstCard() async throws {
        let session = makeSession(killed: false)
        session.fake.connect()
        try await waitUntilConnected(session.fake)
        session.model.screen = .scanner
        session.model.debouncer.reset()

        session.model.handleScan(url(trackA))
        session.model.handleScan(url(trackB))
        try await waitUntilPlaying(session, track: trackA)

        XCTAssertEqual(session.fake.playURIs, ["spotify:track:\(trackA)"])
        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackA)")
        XCTAssertNil(session.model.error)
    }

    func testScanningTheSameCardTwicePlaysItAgain() async throws {
        let session = try await playingSession()
        try await Task.sleep(nanoseconds: 400_000_000)
        XCTAssertGreaterThan(session.fake.currentPosition(), 0)

        session.model.leavePlayer(to: .scanner)
        session.model.handleScan(url(trackA))
        try await waitUntilPlaying(session, track: trackA)

        XCTAssertEqual(session.fake.playURIs.filter { $0 == "spotify:track:\(trackA)" }.count, 2)
        XCTAssertLessThan(session.model.player.progressMs, 1_500)
        XCTAssertTrue(session.model.player.isPlaying)
    }

    func testScanningTenCardsInARowPlaysEachNewTrack() async throws {
        let session = makeSession(killed: false)
        session.fake.connect()
        try await waitUntilConnected(session.fake)
        let tracks = (0..<10).map { String(format: "track%02dxxxxxxxxxxxxxxx", $0) }

        for (index, track) in tracks.enumerated() {
            session.model.screen = .scanner
            session.model.debouncer.reset()
            session.model.handleScan(url(track))
            try await waitUntilPlaying(session, track: track)
            XCTAssertEqual(session.fake.currentURI, "spotify:track:\(track)", "card \(index)")
            XCTAssertTrue(session.model.player.isPlaying, "card \(index)")
            XCTAssertNil(session.model.error, "card \(index)")
            if index < tracks.count - 1 {
                session.model.leavePlayer(to: .scanner)
            }
        }

        XCTAssertEqual(session.fake.playURIs.count, 10)
        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(tracks[9])")
    }

    func testProgressAdvancesStopsOnPauseAndResetsOnNewTrack() async throws {
        let session = try await playingSession()
        let started = session.model.player.progressMs
        try await Task.sleep(nanoseconds: 900_000_000)
        XCTAssertGreaterThan(session.model.player.progressMs, started)

        session.model.togglePlay()
        try await waitUntil(timeout: 2) { !session.model.player.isPlaying }
        let pausedAt = session.model.player.progressMs
        try await Task.sleep(nanoseconds: 600_000_000)
        XCTAssertEqual(session.model.player.progressMs, pausedAt)

        session.model.leavePlayer(to: .scanner)
        session.model.handleScan(url(trackB))
        try await waitUntilPlaying(session, track: trackB)
        XCTAssertLessThan(session.model.player.progressMs, 1_500)
        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackB)")
    }

    func testTimerShowsTheRealTrackDuration() async throws {
        let session = try await playingSession()
        try await waitUntil(timeout: 2) { session.model.player.durationMs == 208_000 }
        XCTAssertEqual(session.model.player.durationMs, 208_000)
        XCTAssertEqual(HiddenPlayerLogic.formatTime(session.model.player.durationMs), "3:28")
    }

    func testReconnectMidSongThenPauseResumeAndRescan() async throws {
        let session = try await playingSession()
        try await waitUntil(timeout: 2) { session.remote.phase == .playing }
        try await Task.sleep(nanoseconds: 150_000_000)
        session.remote.appWentBackground()
        XCTAssertFalse(session.fake.isConnected)
        session.remote.appBecameActive()
        session.model.resyncHiddenPlayer()
        try await waitUntilConnected(session.fake)
        try await waitUntil(timeout: 2) { session.remote.isPlayingRequestedTrack }

        session.model.togglePlay()
        try await waitUntil(timeout: 2) { session.fake.isPaused && !session.model.player.isPlaying }
        session.model.togglePlay()
        try await waitUntil(timeout: 2) { !session.fake.isPaused && session.model.player.isPlaying }

        session.model.leavePlayer(to: .scanner)
        session.model.handleScan(url(trackC))
        try await waitUntilPlaying(session, track: trackC)
        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackC)")
        XCTAssertNil(session.model.error)
    }

    func testBackgroundMidSongThenReturnKeepsPlayback() async throws {
        let session = try await playingSession()
        try await waitUntil(timeout: 2) { session.remote.phase == .playing }
        try await Task.sleep(nanoseconds: 150_000_000)
        session.model.scenePhaseChanged(.background)
        XCTAssertFalse(session.fake.isConnected)

        session.model.scenePhaseChanged(.active)
        try await waitUntilConnected(session.fake)
        try await waitUntil(timeout: 2) { session.model.player.isPlaying && session.model.player.durationMs > 0 }

        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackA)")
        XCTAssertFalse(session.fake.isPaused)
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertEqual(session.model.player.durationMs, 208_000)
        XCTAssertNil(session.model.error)
    }

    func testLeavingThePlayerAndComingBackCanScanAgain() async throws {
        let session = try await playingSession()
        session.model.leavePlayer(to: .home)
        XCTAssertEqual(session.model.screen, .home)

        session.model.openScanner()
        session.model.handleScan(url(trackB))
        try await waitUntilPlaying(session, track: trackB)
        XCTAssertEqual(session.model.screen, .player)
        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackB)")
        XCTAssertTrue(session.model.player.isPlaying)
    }

    func testErrorBannerAppearsOnlyOnRealFailureAndClearsOnSuccess() async throws {
        let failing = makeSession(killed: false)
        failing.fake.isInstalled = false
        failing.fake.connect()
        try await waitUntilConnected(failing.fake)
        failing.fake.disconnect()
        failing.fake.isKilled = true
        failing.model.screen = .scanner
        failing.model.handleScan(url(trackA))
        try await waitUntil(timeout: 4) { failing.model.error != nil }
        XCTAssertNotNil(failing.model.error)
        XCTAssertFalse(failing.remote.isPlayingRequestedTrack)

        let session = try await playingSession()
        session.model.error = .playback
        session.fake.republishPlayerState()
        try await waitUntil(timeout: 2) { session.model.error == nil }
        XCTAssertNil(session.model.error)
        XCTAssertTrue(session.model.player.isPlaying)
    }

    func testDelayedPlayCallbackStillConfirmsPlayback() async throws {
        let session = makeSession(killed: false)
        session.fake.playCallbackDelayNanoseconds = 400_000_000
        session.fake.connect()
        try await waitUntilConnected(session.fake)
        session.model.screen = .scanner
        session.model.handleScan(url(trackA))
        try await waitUntilPlaying(session)
        XCTAssertNil(session.model.error)
        XCTAssertTrue(session.model.player.isPlaying)
    }

    func testLateDuplicateAndOutOfOrderPlayerStateDoesNotRewindTheNewCard() async throws {
        let session = try await playingSession()
        session.model.leavePlayer(to: .scanner)
        session.model.handleScan(url(trackB))
        try await waitUntilPlaying(session, track: trackB)

        session.fake.emit(PlaybackObservation(
            trackURI: "spotify:track:\(trackA)",
            isPaused: false,
            positionMs: 40_000,
            durationMs: 208_000
        ))
        session.fake.duplicatePlayerState = true
        session.fake.republishPlayerState()
        session.fake.emit(PlaybackObservation(
            trackURI: "spotify:track:\(trackB)",
            isPaused: true,
            positionMs: 0,
            durationMs: 208_000
        ))
        try await Task.sleep(nanoseconds: 200_000_000)

        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackB)")
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertFalse(session.fake.isPaused)
        XCTAssertNil(session.model.error)
    }

    func testDelayedPlayerStateStillFillsDuration() async throws {
        let session = makeSession(killed: false)
        session.fake.statePublishDelayNanoseconds = 250_000_000
        session.fake.connect()
        try await waitUntilConnected(session.fake)
        session.model.screen = .scanner
        session.model.handleScan(url(trackA))
        try await waitUntilPlaying(session)
        try await waitUntil(timeout: 2) { session.model.player.durationMs == 208_000 }
        XCTAssertEqual(HiddenPlayerLogic.formatTime(session.model.player.durationMs), "3:28")
    }

    func testConnectionDropDuringPlayReconnectsOnTheNextScan() async throws {
        let session = try await playingSession()
        session.fake.disconnect()
        XCTAssertFalse(session.fake.isConnected)

        session.model.leavePlayer(to: .scanner)
        session.model.handleScan(url(trackB))
        try await waitUntilPlaying(session, track: trackB)
        XCTAssertTrue(session.fake.isConnected)
        XCTAssertEqual(session.fake.currentURI, "spotify:track:\(trackB)")
        XCTAssertNil(session.model.error)
    }

    func testRelinkedTrackURIStillShowsDurationAndKeepsPlaying() async throws {
        let session = makeSession(killed: false)
        session.fake.reportedURIOverride = "spotify:track:7ouMYWpwJ422jRcDASZB7P"
        session.fake.connect()
        try await waitUntilConnected(session.fake)
        session.model.screen = .scanner
        session.model.handleScan(url(trackA))
        try await waitUntil(timeout: 4) {
            session.model.screen == .player
                && session.model.player.isPlaying
                && session.model.player.durationMs == 208_000
                && session.model.error == nil
        }
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertEqual(session.model.player.durationMs, 208_000)
        XCTAssertEqual(HiddenPlayerLogic.formatTime(session.model.player.durationMs), "3:28")
        XCTAssertNil(session.model.error)
        try await Task.sleep(nanoseconds: 1_400_000_000)
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertNil(session.model.error)
        XCTAssertGreaterThan(session.model.player.progressMs, 0)
    }

    func testDelayedDurationIsAppliedWhenItArrives() async throws {
        let session = makeSession(killed: false)
        session.fake.durationDelayNanoseconds = 400_000_000
        session.fake.connect()
        try await waitUntilConnected(session.fake)
        session.model.screen = .scanner
        session.model.handleScan(url(trackA))
        try await waitUntil(timeout: 4) { session.model.player.durationMs == 208_000 }
        XCTAssertEqual(session.model.player.durationMs, 208_000)
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertNil(session.model.error)
    }

    func testBriefPausedStateAfterPlayDoesNotPauseOrShowError() async throws {
        let session = makeSession(killed: false)
        session.fake.pausedAfterPlayNanoseconds = 250_000_000
        session.fake.connect()
        try await waitUntilConnected(session.fake)
        session.model.screen = .scanner
        session.model.handleScan(url(trackA))
        try await waitUntilPlaying(session)
        try await Task.sleep(nanoseconds: 500_000_000)
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertNil(session.model.error)
        XCTAssertEqual(session.fake.pauseCount, 0)
    }

    func testPreviousTrackStateBeforeRelinkedPlayStillConfirms() async throws {
        let session = try await playingSession()
        session.model.leavePlayer(to: .scanner)
        session.fake.emitPreviousTrackFirst = true
        session.fake.reportedURIOverride = "spotify:track:7ouMYWpwJ422jRcDASZB7P"
        session.model.handleScan(url(trackB))
        try await waitUntil(timeout: 4) {
            session.model.player.isPlaying && session.model.player.durationMs == 208_000 && session.model.error == nil
        }
        XCTAssertEqual(session.fake.playURIs.last, "spotify:track:\(trackB)")
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertNil(session.model.error)
    }

    func testScannerClearsPlaybackErrorBanner() async throws {
        let session = try await playingSession()
        session.model.error = .playback
        session.model.leavePlayer(to: .scanner)
        XCTAssertEqual(session.model.screen, .scanner)
        XCTAssertNil(session.model.error)
    }

    func testSubscribeHappensOncePerConnection() async throws {
        let session = try await playingSession()
        let first = session.fake.subscribeCount
        session.remote.refreshSnapshot()
        session.remote.refreshSnapshot()
        session.model.resyncHiddenPlayer()
        try await Task.sleep(nanoseconds: 150_000_000)
        XCTAssertEqual(session.fake.subscribeCount, first)

        session.remote.appWentBackground()
        session.remote.appBecameActive()
        try await waitUntilConnected(session.fake)
        try await waitUntil(timeout: 2) { session.fake.subscribeCount == first + 1 }
        XCTAssertEqual(session.fake.subscribeCount, first + 1)
    }

    private struct Session {
        let fake: FakeSpotifyTransport
        let remote: SpotifyRemote
        let model: AppModel
    }

    private func makeSession(killed: Bool) -> Session {
        let fake = FakeSpotifyTransport()
        fake.isKilled = killed
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        let model = AppModel(spotify: remote)
        model.demoMode = false
        return Session(fake: fake, remote: remote, model: model)
    }

    private func playingSession() async throws -> Session {
        let session = makeSession(killed: false)
        session.fake.connect()
        try await waitUntilConnected(session.fake)
        session.model.screen = .scanner
        session.model.debouncer.reset()
        session.model.handleScan(url(trackA))
        try await waitUntilPlaying(session)
        return session
    }

    private func url(_ track: String) -> String {
        "https://open.spotify.com/track/\(track)"
    }

    private func waitUntilPlaying(_ session: Session, track: String? = nil) async throws {
        let expected = track.map { "spotify:track:\($0)" }
        try await waitUntil(timeout: 4) {
            session.model.screen == .player
                && session.model.player.isPlaying
                && session.model.error == nil
                && (expected == nil || session.fake.currentURI == expected)
                && !session.fake.isPaused
        }
        XCTAssertEqual(session.model.screen, .player)
        XCTAssertTrue(session.model.player.isPlaying)
        XCTAssertNil(session.model.error)
        if let expected {
            XCTAssertEqual(session.fake.currentURI, expected)
        }
    }

    private func waitUntilConnected(_ fake: FakeSpotifyTransport) async throws {
        try await waitUntil(timeout: 2) { fake.isConnected }
        XCTAssertTrue(fake.isConnected)
    }

    private func waitUntil(timeout: TimeInterval, _ predicate: @escaping () -> Bool) async throws {
        let deadline = Date().addingTimeInterval(timeout)
        while !predicate() && Date() < deadline {
            try await Task.sleep(nanoseconds: 20_000_000)
        }
    }
}
