import XCTest
@testable import Nakarat

@MainActor
final class ReviewFixTests: XCTestCase {
    private let trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private let trackB = "11dFghVXANMlKmJXsNCbNl"
    private let relink = "spotify:track:7ouMYWpwJ422jRcDASZB7P"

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

    func testLeaveDuringStartDoesNotLetPreviewPauseLater() async throws {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        fake.playStartDelayNanoseconds = 400_000_000
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try await waitUntilConnected(fake)
        let model = AppModel(spotify: remote)
        model.demoMode = false
        model.gameMode = .preview
        model.screen = .scanner
        model.debouncer.reset()

        model.handleScan("https://open.spotify.com/track/\(trackA)")
        try await Task.sleep(nanoseconds: 80_000_000)
        model.leavePlayer(to: .scanner)

        try await Task.sleep(nanoseconds: 900_000_000)
        XCTAssertEqual(model.screen, .scanner)
        XCTAssertEqual(fake.pauseCount, 0)
        XCTAssertNil(model.error)
    }

    func testHungPlayCallbackConfirmsFromPlayerState() async throws {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        fake.playCallbackHangs = true
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try await waitUntilConnected(fake)

        try await remote.play(trackId: trackA)

        XCTAssertTrue(remote.snapshot.isPlaying)
        XCTAssertTrue(remote.isPlaybackConfirmed)
        XCTAssertEqual(fake.currentURI, "spotify:track:\(trackA)")
    }

    func testPauseInSpotifyAfterSettleStopsTheVinyl() async throws {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try await waitUntilConnected(fake)
        try await remote.play(trackId: trackA)
        XCTAssertTrue(remote.snapshot.isPlaying)

        try await Task.sleep(nanoseconds: 500_000_000)
        await fake.pause()
        fake.republishPlayerState()
        try await Task.sleep(nanoseconds: 80_000_000)

        XCTAssertTrue(fake.isPaused)
        XCTAssertFalse(remote.snapshot.isPlaying)
    }

    func testTrackEndAfterSettleStopsTheVinyl() async throws {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try await waitUntilConnected(fake)
        try await remote.play(trackId: trackA)
        try await Task.sleep(nanoseconds: 500_000_000)

        fake.emit(PlaybackObservation(
            trackURI: "spotify:track:\(trackA)",
            isPaused: true,
            positionMs: 208_000,
            durationMs: 208_000
        ))
        try await Task.sleep(nanoseconds: 80_000_000)

        XCTAssertFalse(remote.snapshot.isPlaying)
        XCTAssertEqual(remote.snapshot.progressMs, 208_000)
    }

    func testStaleProgressFromAnotherTrackIsIgnored() async throws {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try await waitUntilConnected(fake)
        try await remote.play(trackId: trackA)
        let duration = remote.snapshot.durationMs
        let progress = remote.snapshot.progressMs

        fake.emit(PlaybackObservation(
            trackURI: "spotify:track:\(trackB)",
            isPaused: false,
            positionMs: 90_000,
            durationMs: 120_000
        ))
        try await Task.sleep(nanoseconds: 80_000_000)

        XCTAssertEqual(remote.snapshot.durationMs, duration)
        XCTAssertLessThan(remote.snapshot.progressMs, 5_000)
        XCTAssertGreaterThanOrEqual(remote.snapshot.progressMs, progress)
    }

    func testSkipAfterRelinkIsNotAccepted() async throws {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        fake.reportedURIOverride = relink
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try await waitUntilConnected(fake)
        do {
            try await remote.play(trackId: trackA)
            XCTFail("A different reported URI must not confirm the scanned track")
        } catch {
            XCTAssertFalse(remote.isPlayingRequestedTrack)
        }
        let duration = remote.snapshot.durationMs

        fake.emit(PlaybackObservation(
            trackURI: "spotify:track:\(trackB)",
            isPaused: false,
            positionMs: 44_000,
            durationMs: 180_000
        ))
        try await Task.sleep(nanoseconds: 80_000_000)

        XCTAssertEqual(remote.snapshot.durationMs, duration)
        XCTAssertLessThan(remote.snapshot.progressMs, 5_000)
        XCTAssertFalse(remote.isPlayingRequestedTrack)
    }

    func testAuthErrorMapping() {
        XCTAssertEqual(SpotifyAuthErrorMapper.classify("access_denied"), .notAllowlisted)
        XCTAssertEqual(SpotifyAuthErrorMapper.classify("unauthorized_client"), .notAllowlisted)
        XCTAssertEqual(SpotifyAuthErrorMapper.classify("User is not registered"), .notAllowlisted)
        XCTAssertEqual(SpotifyAuthErrorMapper.classify("development mode"), .notAllowlisted)
        XCTAssertEqual(SpotifyAuthErrorMapper.classify("PREMIUM_REQUIRED"), .premiumRequired)
        XCTAssertEqual(SpotifyAuthErrorMapper.classify("Need Spotify Premium"), .premiumRequired)
        XCTAssertEqual(SpotifyAuthErrorMapper.classify("spotify_not_installed"), .spotifyMissing)
        XCTAssertEqual(SpotifyAuthErrorMapper.classify("AUTHENTICATION_SERVICE_UNAVAILABLE"), .spotifyMissing)
        XCTAssertEqual(SpotifyAuthErrorMapper.classify("Unknown error"), .generic)
        XCTAssertEqual(SpotifyAuthErrorMapper.classify("NO_CALLER_ERROR"), .generic)
        XCTAssertEqual(SpotifyAuthErrorMapper.classify(nil, spotifyInstalled: false), .spotifyMissing)
        XCTAssertEqual(
            Copy.turkish.notAllowlisted,
            "Bu Spotify hesabı henüz Nakarat beta listesinde değil."
        )
    }

    func testTransportResumeBoxClaimsOnce() {
        let box = TransportResumeBox()
        XCTAssertTrue(box.claim())
        XCTAssertFalse(box.claim())
    }

    private func waitUntilConnected(_ fake: FakeSpotifyTransport) async throws {
        let deadline = Date().addingTimeInterval(1)
        while !fake.isConnected && Date() < deadline {
            try await Task.sleep(nanoseconds: 20_000_000)
        }
        XCTAssertTrue(fake.isConnected)
    }
}
