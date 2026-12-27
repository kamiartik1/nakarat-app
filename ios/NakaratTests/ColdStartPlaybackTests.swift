import XCTest
@testable import Nakarat

final class ColdStartPlaybackMachineTests: XCTestCase {
    func testKilledSpotifyWithTokenProbesThenWakes() {
        var phase = PlaybackPhase.idle
        phase = ColdStartPlaybackMachine.reduce(phase, .scan(connected: false, hasToken: true))
        XCTAssertEqual(phase, .probingConnection)
        phase = ColdStartPlaybackMachine.reduce(phase, .connectFailed)
        XCTAssertEqual(phase, .wakingSpotify)
        XCTAssertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
        phase = ColdStartPlaybackMachine.reduce(phase, .wakeAccepted)
        XCTAssertEqual(phase, .waitingForSpotifyReturn)
        XCTAssertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
        phase = ColdStartPlaybackMachine.reduce(phase, .spotifyReturned)
        XCTAssertEqual(phase, .reconnecting)
        phase = ColdStartPlaybackMachine.reduce(phase, .connectSucceeded)
        XCTAssertEqual(phase, .confirmingPlayback)
        phase = ColdStartPlaybackMachine.reduce(phase, .requestedTrackPlaying)
        XCTAssertEqual(phase, .playing)
        XCTAssertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
    }

    func testKilledSpotifyWithoutTokenWakesImmediately() {
        let phase = ColdStartPlaybackMachine.reduce(.idle, .scan(connected: false, hasToken: false))
        XCTAssertEqual(phase, .wakingSpotify)
    }

    func testPlayCallbackErrorMovesToConfirmationRatherThanFailure() {
        var phase = ColdStartPlaybackMachine.reduce(.idle, .scan(connected: true, hasToken: true))
        XCTAssertEqual(phase, .issuingPlay)
        phase = ColdStartPlaybackMachine.reduce(phase, .playCallbackFailed)
        XCTAssertEqual(phase, .confirmingPlayback)
        XCTAssertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
        phase = ColdStartPlaybackMachine.reduce(phase, .requestedTrackPlaying)
        XCTAssertEqual(phase, .playing)
    }

    func testErrorIsAllowedOnlyAfterRetriesAreExhausted() {
        var phase = PlaybackPhase.reconnecting
        phase = ColdStartPlaybackMachine.reduce(phase, .connectFailed)
        XCTAssertEqual(phase, .reconnecting)
        XCTAssertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
        phase = ColdStartPlaybackMachine.reduce(phase, .retriesExhausted)
        XCTAssertEqual(phase, .failed)
        XCTAssertTrue(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
    }
}

@MainActor
final class FakeSpotifyPlaybackTests: XCTestCase {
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

    func testColdStartWakesKilledSpotifyAndPlaysScannedTrack() async throws {
        let fake = FakeSpotifyTransport()
        fake.isKilled = true
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")

        try await remote.play(trackId: trackA)

        XCTAssertEqual(fake.authorizeURIs, ["spotify:track:\(trackA)"])
        XCTAssertFalse(fake.isKilled)
        XCTAssertTrue(fake.isConnected)
        XCTAssertEqual(fake.currentURI, "spotify:track:\(trackA)")
        XCTAssertFalse(fake.isPaused)
        XCTAssertTrue(remote.snapshot.isPlaying)
        XCTAssertTrue(remote.isPlayingRequestedTrack)
        XCTAssertEqual(remote.phase, .playing)
        XCTAssertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(remote.phase))
    }

    func testColdStartScanDoesNotShowPlaybackError() async {
        let fake = FakeSpotifyTransport()
        fake.isKilled = true
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        let model = AppModel(spotify: remote)
        model.demoMode = false
        model.screen = .scanner
        model.debouncer.reset()

        model.handleScan("https://open.spotify.com/track/\(trackA)")
        let deadline = Date().addingTimeInterval(3)
        while remote.phase != .playing && model.error == nil && Date() < deadline {
            try? await Task.sleep(nanoseconds: 30_000_000)
        }

        XCTAssertEqual(model.screen, .player)
        XCTAssertNil(model.error)
        XCTAssertTrue(model.player.isPlaying)
        XCTAssertEqual(fake.authorizeURIs, ["spotify:track:\(trackA)"])
    }

    func testConnectFailingTwiceThenSucceedingPlaysWithoutWaking() async throws {
        let fake = FakeSpotifyTransport()
        fake.isKilled = false
        fake.connectFailuresRemaining = 2
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")

        try await remote.play(trackId: trackA)

        XCTAssertTrue(fake.authorizeURIs.isEmpty)
        XCTAssertGreaterThanOrEqual(fake.connectCount, 3)
        XCTAssertEqual(fake.playURIs, ["spotify:track:\(trackA)"])
        XCTAssertTrue(remote.snapshot.isPlaying)
        XCTAssertTrue(remote.isPlayingRequestedTrack)
    }

    func testPlayCallbackErrorStillShowsPlayingWhenRequestedTrackIsPlaying() async throws {
        let fake = FakeSpotifyTransport()
        fake.isKilled = false
        fake.accessToken = "saved-token"
        fake.playCallbackFails = true
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try await waitUntilConnected(fake)

        try await remote.play(trackId: trackA)

        XCTAssertEqual(fake.currentURI, "spotify:track:\(trackA)")
        XCTAssertFalse(fake.isPaused)
        XCTAssertTrue(remote.snapshot.isPlaying)
        XCTAssertTrue(remote.isPlayingRequestedTrack)
        XCTAssertEqual(remote.phase, .playing)
    }

    func testBackgroundAndForegroundMidPlayKeepsRequestedTrackPlaying() async throws {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try await waitUntilConnected(fake)
        try await remote.play(trackId: trackA)

        remote.appWentBackground()
        XCTAssertFalse(fake.isConnected)

        remote.appBecameActive()
        try await waitUntilConnected(fake)
        let deadline = Date().addingTimeInterval(1)
        while !remote.snapshot.isPlaying && Date() < deadline {
            try? await Task.sleep(nanoseconds: 20_000_000)
        }

        XCTAssertTrue(fake.isConnected)
        XCTAssertEqual(fake.currentURI, "spotify:track:\(trackA)")
        XCTAssertFalse(fake.isPaused)
        XCTAssertTrue(remote.isPlayingRequestedTrack)
    }

    func testRapidDoubleScanStartsOnlyTheFirstPlay() async {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try? await waitUntilConnected(fake)
        let model = AppModel(spotify: remote)
        model.demoMode = false
        model.screen = .scanner
        model.debouncer.reset()

        model.handleScan("https://open.spotify.com/track/\(trackA)")
        model.handleScan("https://open.spotify.com/track/\(trackB)")

        let deadline = Date().addingTimeInterval(3)
        while remote.phase != .playing && model.error == nil && Date() < deadline {
            try? await Task.sleep(nanoseconds: 20_000_000)
        }

        XCTAssertEqual(model.screen, .player)
        XCTAssertNil(model.error)
        XCTAssertEqual(fake.playURIs, ["spotify:track:\(trackA)"])
        XCTAssertEqual(fake.currentURI, "spotify:track:\(trackA)")
        XCTAssertTrue(fake.authorizeURIs.isEmpty)
    }

    func testSecondScanWhileConnectedPlaysImmediately() async throws {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try await waitUntilConnected(fake)

        try await remote.play(trackId: trackA)
        let wakesAfterFirst = fake.authorizeURIs.count
        let started = Date()
        try await remote.play(trackId: trackB)
        let elapsed = Date().timeIntervalSince(started)

        XCTAssertEqual(fake.authorizeURIs.count, wakesAfterFirst)
        XCTAssertEqual(fake.playURIs.last, "spotify:track:\(trackB)")
        XCTAssertEqual(fake.currentURI, "spotify:track:\(trackB)")
        XCTAssertTrue(remote.isPlayingRequestedTrack)
        XCTAssertLessThan(elapsed, 1.0)
    }

    private func waitUntilConnected(_ fake: FakeSpotifyTransport) async throws {
        let deadline = Date().addingTimeInterval(1)
        while !fake.isConnected && Date() < deadline {
            try await Task.sleep(nanoseconds: 20_000_000)
        }
        XCTAssertTrue(fake.isConnected)
    }
}
