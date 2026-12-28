import XCTest
@testable import Nakarat

final class PlaybackReconcilerTests: XCTestCase {
    private let requested = "spotify:track:4cOdK2wGLETKBW3PvgPWqT"

    func testCallbackErrorStillSucceedsWhenRequestedTrackIsPlaying() {
        let observation = PlaybackObservation(
            trackURI: requested,
            isPaused: false,
            positionMs: 1200,
            durationMs: 208000
        )
        let confirmation = PlaybackReconciler.confirm(requestedURI: requested, observation: observation)
        XCTAssertEqual(confirmation, .requestedTrackPlaying)

        let decision = PlaybackReconciler.decide(
            confirmation: confirmation,
            callbackFailed: true,
            attempt: 1
        )
        XCTAssertEqual(decision, .succeeded)
        XCTAssertFalse(PlaybackReconciler.shouldShowPlaybackError(decision))
    }

    func testPreviousTrackPlayingIsNotTreatedAsSuccess() {
        let observation = PlaybackObservation(
            trackURI: "spotify:track:11dFghVXANMlKmJXsNCbNl",
            isPaused: false,
            positionMs: 44000,
            durationMs: 180000
        )
        let confirmation = PlaybackReconciler.confirm(requestedURI: requested, observation: observation)
        XCTAssertEqual(confirmation, .differentTrack)

        XCTAssertEqual(
            PlaybackReconciler.decide(confirmation: confirmation, callbackFailed: true, attempt: 1),
            .retry
        )
        XCTAssertEqual(
            PlaybackReconciler.decide(confirmation: confirmation, callbackFailed: true, attempt: 3),
            .failed
        )
    }

    func testPausedRequestedTrackRetriesBeforeFailing() {
        let observation = PlaybackObservation(
            trackURI: "4cOdK2wGLETKBW3PvgPWqT",
            isPaused: true,
            positionMs: 0,
            durationMs: 208000
        )
        let confirmation = PlaybackReconciler.confirm(requestedURI: requested, observation: observation)
        XCTAssertEqual(confirmation, .requestedTrackPaused)
        XCTAssertEqual(
            PlaybackReconciler.decide(confirmation: confirmation, callbackFailed: true, attempt: 2),
            .retry
        )
        XCTAssertEqual(
            PlaybackReconciler.decide(confirmation: confirmation, callbackFailed: true, attempt: 3),
            .failed
        )
    }

    func testMissingPlayerStateRetriesThenFailsOnlyAfterLastAttempt() {
        XCTAssertEqual(
            PlaybackReconciler.confirm(requestedURI: requested, observation: nil),
            .unknown
        )
        XCTAssertEqual(
            PlaybackReconciler.decide(confirmation: .unknown, callbackFailed: true, attempt: 1),
            .retry
        )
        XCTAssertEqual(
            PlaybackReconciler.decide(confirmation: .unknown, callbackFailed: true, attempt: 3),
            .failed
        )
        XCTAssertTrue(
            PlaybackReconciler.shouldShowPlaybackError(
                PlaybackReconciler.decide(confirmation: .unknown, callbackFailed: true, attempt: 3)
            )
        )
    }

    func testSuccessfulCallbackWithoutStateCanSucceedOnLastAttempt() {
        let decision = PlaybackReconciler.decide(
            confirmation: .unknown,
            callbackFailed: false,
            attempt: 3
        )
        XCTAssertEqual(decision, .succeeded)
        XCTAssertFalse(PlaybackReconciler.shouldShowPlaybackError(decision))
    }

    func testRelinkedPlayingURICountsAsStartedAfterPlay() {
        let observation = PlaybackObservation(
            trackURI: "spotify:track:7ouMYWpwJ422jRcDASZB7P",
            isPaused: false,
            positionMs: 800,
            durationMs: 208000
        )
        XCTAssertEqual(
            PlaybackReconciler.confirm(requestedURI: requested, observation: observation),
            .differentTrack
        )
        XCTAssertFalse(
            PlaybackReconciler.playbackStarted(
                requestedURI: requested,
                observation: observation,
                trackURIBeforePlay: "spotify:track:11dFghVXANMlKmJXsNCbNl"
            )
        )
        XCTAssertFalse(
            PlaybackReconciler.playbackStarted(
                requestedURI: requested,
                observation: PlaybackObservation(
                    trackURI: "spotify:track:11dFghVXANMlKmJXsNCbNl",
                    isPaused: false,
                    positionMs: 44000,
                    durationMs: 180000
                ),
                trackURIBeforePlay: "spotify:track:11dFghVXANMlKmJXsNCbNl"
            )
        )
    }

    func testTrackIDParsingAcceptsURIAndBareID() {
        XCTAssertEqual(PlaybackReconciler.trackID(from: requested), "4cOdK2wGLETKBW3PvgPWqT")
        XCTAssertEqual(PlaybackReconciler.trackID(from: "4cOdK2wGLETKBW3PvgPWqT"), "4cOdK2wGLETKBW3PvgPWqT")
        XCTAssertNil(PlaybackReconciler.trackID(from: "spotify:album:123"))
    }

    func testSkipAfterAcceptedRelinkIsNotTreatedAsStarted() {
        let relink = "spotify:track:7ouMYWpwJ422jRcDASZB7P"
        let skip = PlaybackObservation(
            trackURI: "spotify:track:11dFghVXANMlKmJXsNCbNl",
            isPaused: false,
            positionMs: 2000,
            durationMs: 180000
        )
        XCTAssertFalse(
            PlaybackReconciler.playbackStarted(
                requestedURI: requested,
                observation: PlaybackObservation(
                    trackURI: relink,
                    isPaused: false,
                    positionMs: 800,
                    durationMs: 208000
                ),
                trackURIBeforePlay: "spotify:track:11dFghVXANMlKmJXsNCbNl"
            )
        )
        XCTAssertFalse(
            PlaybackReconciler.playbackStarted(
                requestedURI: requested,
                observation: skip,
                trackURIBeforePlay: "spotify:track:11dFghVXANMlKmJXsNCbNl",
                acceptedRelinkURI: relink
            )
        )
    }

    func testResumeDoesNotExtrapolateFromThePausedSample() {
        let paused = PlaybackObservation(
            trackURI: requested,
            isPaused: true,
            positionMs: 17_000,
            durationMs: 208_000,
            sampledAtMs: 1_000
        )
        XCTAssertEqual(PlaybackReconciler.livePositionMs(paused, nowMs: 3_000), 17_000)

        let resumed = PlaybackObservation(
            trackURI: requested,
            isPaused: false,
            positionMs: 17_000,
            durationMs: 208_000,
            sampledAtMs: 1_000
        )
        XCTAssertEqual(
            PlaybackReconciler.displayPositionMs(resumed, previousPaused: true, nowMs: 3_000),
            17_000
        )
        XCTAssertEqual(
            PlaybackReconciler.displayPositionMs(resumed, previousPaused: false, nowMs: 3_000),
            19_000
        )
    }
}
