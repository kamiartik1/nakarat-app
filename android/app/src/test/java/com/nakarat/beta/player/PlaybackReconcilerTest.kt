package com.nakarat.beta.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackReconcilerTest {
    private val requested = "spotify:track:4cOdK2wGLETKBW3PvgPWqT"

    @Test
    fun callbackErrorStillSucceedsWhenRequestedTrackIsPlaying() {
        val observation = PlaybackObservation(
            trackURI = requested,
            isPaused = false,
            positionMs = 1200,
            durationMs = 208000,
        )
        val confirmation = PlaybackReconciler.confirm(requested, observation)
        assertEquals(PlaybackConfirmation.REQUESTED_TRACK_PLAYING, confirmation)

        val decision = PlaybackReconciler.decide(
            confirmation = confirmation,
            callbackFailed = true,
            attempt = 1,
        )
        assertEquals(PlaybackAttemptDecision.SUCCEEDED, decision)
        assertFalse(PlaybackReconciler.shouldShowPlaybackError(decision))
    }

    @Test
    fun previousTrackPlayingIsNotTreatedAsSuccess() {
        val observation = PlaybackObservation(
            trackURI = "spotify:track:11dFghVXANMlKmJXsNCbNl",
            isPaused = false,
            positionMs = 44000,
            durationMs = 180000,
        )
        val confirmation = PlaybackReconciler.confirm(requested, observation)
        assertEquals(PlaybackConfirmation.DIFFERENT_TRACK, confirmation)
        assertEquals(
            PlaybackAttemptDecision.RETRY,
            PlaybackReconciler.decide(confirmation, callbackFailed = true, attempt = 1),
        )
        assertEquals(
            PlaybackAttemptDecision.FAILED,
            PlaybackReconciler.decide(confirmation, callbackFailed = true, attempt = 3),
        )
    }

    @Test
    fun pausedRequestedTrackRetriesBeforeFailing() {
        val observation = PlaybackObservation(
            trackURI = "4cOdK2wGLETKBW3PvgPWqT",
            isPaused = true,
            positionMs = 0,
            durationMs = 208000,
        )
        val confirmation = PlaybackReconciler.confirm(requested, observation)
        assertEquals(PlaybackConfirmation.REQUESTED_TRACK_PAUSED, confirmation)
        assertEquals(
            PlaybackAttemptDecision.RETRY,
            PlaybackReconciler.decide(confirmation, callbackFailed = true, attempt = 2),
        )
        assertEquals(
            PlaybackAttemptDecision.FAILED,
            PlaybackReconciler.decide(confirmation, callbackFailed = true, attempt = 3),
        )
    }

    @Test
    fun missingPlayerStateRetriesThenFailsOnlyAfterLastAttempt() {
        assertEquals(
            PlaybackConfirmation.UNKNOWN,
            PlaybackReconciler.confirm(requested, null),
        )
        assertEquals(
            PlaybackAttemptDecision.RETRY,
            PlaybackReconciler.decide(PlaybackConfirmation.UNKNOWN, callbackFailed = true, attempt = 1),
        )
        assertEquals(
            PlaybackAttemptDecision.FAILED,
            PlaybackReconciler.decide(PlaybackConfirmation.UNKNOWN, callbackFailed = true, attempt = 3),
        )
        assertTrue(
            PlaybackReconciler.shouldShowPlaybackError(
                PlaybackReconciler.decide(PlaybackConfirmation.UNKNOWN, callbackFailed = true, attempt = 3),
            ),
        )
    }

    @Test
    fun successfulCallbackWithoutStateCanSucceedOnLastAttempt() {
        val decision = PlaybackReconciler.decide(
            confirmation = PlaybackConfirmation.UNKNOWN,
            callbackFailed = false,
            attempt = 3,
        )
        assertEquals(PlaybackAttemptDecision.SUCCEEDED, decision)
        assertFalse(PlaybackReconciler.shouldShowPlaybackError(decision))
    }

    @Test
    fun relinkedPlayingUriCountsAsStartedAfterPlay() {
        val observation = PlaybackObservation(
            trackURI = "spotify:track:7ouMYWpwJ422jRcDASZB7P",
            isPaused = false,
            positionMs = 800,
            durationMs = 208000,
        )
        assertEquals(PlaybackConfirmation.DIFFERENT_TRACK, PlaybackReconciler.confirm(requested, observation))
        assertFalse(
            PlaybackReconciler.playbackStarted(
                requested,
                observation,
                "spotify:track:11dFghVXANMlKmJXsNCbNl",
            ),
        )
        assertFalse(
            PlaybackReconciler.playbackStarted(
                requested,
                PlaybackObservation(
                    trackURI = "spotify:track:11dFghVXANMlKmJXsNCbNl",
                    isPaused = false,
                    positionMs = 44000,
                    durationMs = 180000,
                ),
                "spotify:track:11dFghVXANMlKmJXsNCbNl",
            ),
        )
    }

    @Test
    fun trackIdParsingAcceptsUriAndBareId() {
        assertEquals("4cOdK2wGLETKBW3PvgPWqT", PlaybackReconciler.trackID(requested))
        assertEquals("4cOdK2wGLETKBW3PvgPWqT", PlaybackReconciler.trackID("4cOdK2wGLETKBW3PvgPWqT"))
        assertNull(PlaybackReconciler.trackID("spotify:album:123"))
    }

    @Test
    fun skipAfterAcceptedRelinkIsNotTreatedAsStarted() {
        val relink = "spotify:track:7ouMYWpwJ422jRcDASZB7P"
        assertFalse(
            PlaybackReconciler.playbackStarted(
                requested,
                PlaybackObservation(relink, isPaused = false, positionMs = 800, durationMs = 208000),
                "spotify:track:11dFghVXANMlKmJXsNCbNl",
            ),
        )
        assertFalse(
            PlaybackReconciler.playbackStarted(
                requested,
                PlaybackObservation(
                    trackURI = "spotify:track:11dFghVXANMlKmJXsNCbNl",
                    isPaused = false,
                    positionMs = 2000,
                    durationMs = 180000,
                ),
                "spotify:track:11dFghVXANMlKmJXsNCbNl",
                relink,
            ),
        )
    }

    @Test
    fun resumeDoesNotExtrapolateFromThePausedSample() {
        val paused = PlaybackObservation(requested, isPaused = true, positionMs = 17_000, durationMs = 208_000, sampledAtMs = 1_000L)
        assertEquals(17_000, PlaybackReconciler.livePositionMs(paused, 3_000L))
        val resumed = PlaybackObservation(requested, isPaused = false, positionMs = 17_000, durationMs = 208_000, sampledAtMs = 1_000L)
        assertEquals(17_000, PlaybackReconciler.displayPositionMs(resumed, previousPaused = true, nowMs = 3_000L))
        assertEquals(19_000, PlaybackReconciler.displayPositionMs(resumed, previousPaused = false, nowMs = 3_000L))
    }
}
