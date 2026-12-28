import XCTest
@testable import Nakarat

final class HiddenPlayerLogicTests: XCTestCase {
    func testSnapshotDropsPausedFlagIntoPlayingState() {
        let playing = HiddenPlayerLogic.snapshot(isPaused: false, positionMs: 42000, durationMs: 208000)
        XCTAssertTrue(playing.isPlaying)
        XCTAssertEqual(playing.progressMs, 42000)
        XCTAssertEqual(playing.durationMs, 208000)

        let paused = HiddenPlayerLogic.snapshot(isPaused: true, positionMs: -12, durationMs: -1)
        XCTAssertFalse(paused.isPlaying)
        XCTAssertEqual(paused.progressMs, 0)
        XCTAssertEqual(paused.durationMs, 0)
    }

    func testHiddenModeNeverExposesMetadata() {
        let visible = HiddenPlayerLogic.visibleMetadata(
            title: "Gizli Şarkı",
            artist: "Sanatçı",
            album: "Albüm",
            year: "1999"
        )
        XCTAssertTrue(visible.isEmpty)
    }

    func testProgressAndTimeFormatting() {
        let snapshot = HiddenPlaybackSnapshot(isPlaying: true, progressMs: 42000, durationMs: 208000)
        XCTAssertEqual(HiddenPlayerLogic.progressFraction(snapshot), 42000.0 / 208000.0, accuracy: 0.0001)
        XCTAssertEqual(HiddenPlayerLogic.formatTime(42000), "0:42")
        XCTAssertEqual(HiddenPlayerLogic.formatTime(208000), "3:28")
        XCTAssertEqual(HiddenPlayerLogic.formatTime(-5), "0:00")
        XCTAssertEqual(
            HiddenPlayerLogic.progressFraction(.idle),
            0.08,
            accuracy: 0.0001
        )
    }

    func testPreviewModeStopsAtThirtySeconds() {
        XCTAssertFalse(HiddenPlayerLogic.shouldStopPreview(elapsedMs: 29_999, mode: .preview))
        XCTAssertTrue(HiddenPlayerLogic.shouldStopPreview(elapsedMs: 30_000, mode: .preview))
        XCTAssertFalse(HiddenPlayerLogic.shouldStopPreview(elapsedMs: 45_000, mode: .full))
    }

    func testInterpolatedProgressAdvancesOnlyWhilePlayingAndCapsAtDuration() {
        XCTAssertEqual(
            HiddenPlayerLogic.interpolatedProgress(anchorMs: 0, elapsedMs: 1500, isPlaying: true, durationMs: 216_000),
            1500
        )
        XCTAssertEqual(
            HiddenPlayerLogic.interpolatedProgress(anchorMs: 1500, elapsedMs: 800, isPlaying: false, durationMs: 216_000),
            1500
        )
        XCTAssertEqual(
            HiddenPlayerLogic.interpolatedProgress(anchorMs: 215_500, elapsedMs: 2_000, isPlaying: true, durationMs: 216_000),
            216_000
        )
    }

    func testDemoTickCapsAtDuration() {
        XCTAssertEqual(HiddenPlayerLogic.tickDemo(progressMs: 207_800, durationMs: 208_000), 208_000)
        XCTAssertEqual(HiddenPlayerLogic.statusLabel(isPlaying: true, playing: "PLAY", paused: "PAUSE"), "PLAY")
        XCTAssertEqual(HiddenPlayerLogic.statusLabel(isPlaying: false, playing: "PLAY", paused: "PAUSE"), "PAUSE")
    }

    func testVinylHoldsAngleWhenPausedAndAdvancesWhenPlaying() {
        XCTAssertEqual(VinylSpin.angle(base: 40, spinning: false, elapsedSeconds: 2), 40, accuracy: 0.01)
        XCTAssertEqual(VinylSpin.angle(base: 0, spinning: true, elapsedSeconds: 1.6), 180, accuracy: 0.01)
        XCTAssertEqual(VinylSpin.scanSuccessNanoseconds, 350_000_000)
    }

    func testPlayPlannerPrefersLiveRemoteThenReconnectThenWake() {
        XCTAssertEqual(SpotifyPlayPlanner.plan(isRemoteConnected: true, hasAccessToken: true), .playOnRemote)
        XCTAssertEqual(SpotifyPlayPlanner.plan(isRemoteConnected: false, hasAccessToken: true), .reconnectThenPlay)
        XCTAssertEqual(SpotifyPlayPlanner.plan(isRemoteConnected: false, hasAccessToken: false), .wakeSpotifyAndPlay)
    }
}
