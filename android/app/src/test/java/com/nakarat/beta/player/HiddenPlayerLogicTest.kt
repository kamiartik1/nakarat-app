package com.nakarat.beta.player

import com.nakarat.beta.data.GameMode
import com.nakarat.beta.player.PlaybackProgressClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenPlayerLogicTest {
    @Test
    fun snapshotDropsPausedFlagIntoPlayingState() {
        val playing = HiddenPlayerLogic.snapshot(isPaused = false, positionMs = 42000, durationMs = 208000)
        assertTrue(playing.isPlaying)
        assertEquals(42000, playing.progressMs)
        assertEquals(208000, playing.durationMs)

        val paused = HiddenPlayerLogic.snapshot(isPaused = true, positionMs = -12, durationMs = -1)
        assertFalse(paused.isPlaying)
        assertEquals(0, paused.progressMs)
        assertEquals(0, paused.durationMs)
    }

    @Test
    fun hiddenModeNeverExposesMetadata() {
        val visible = HiddenPlayerLogic.visibleMetadata(
            title = "Gizli Şarkı",
            artist = "Sanatçı",
            album = "Albüm",
            year = "1999",
        )
        assertTrue(visible.isEmpty())
    }

    @Test
    fun progressAndTimeFormatting() {
        val snapshot = HiddenPlaybackSnapshot(isPlaying = true, progressMs = 42000, durationMs = 208000)
        assertEquals(42000.0 / 208000.0, HiddenPlayerLogic.progressFraction(snapshot), 0.0001)
        assertEquals("0:42", HiddenPlayerLogic.formatTime(42000))
        assertEquals("3:28", HiddenPlayerLogic.formatTime(208000))
        assertEquals("0:00", HiddenPlayerLogic.formatTime(-5))
        assertEquals(0.08, HiddenPlayerLogic.progressFraction(HiddenPlaybackSnapshot.idle), 0.0001)
    }

    @Test
    fun previewModeStopsAtThirtySeconds() {
        assertFalse(HiddenPlayerLogic.shouldStopPreview(29_999, GameMode.SHORT_PREVIEWS))
        assertTrue(HiddenPlayerLogic.shouldStopPreview(30_000, GameMode.SHORT_PREVIEWS))
        assertFalse(HiddenPlayerLogic.shouldStopPreview(45_000, GameMode.FULL_SONGS))
    }

    @Test
    fun liveTickAdvancesFromPlaybackPosition() {
        assertEquals(1_750, HiddenPlayerLogic.tickLive(1_500, 216_000, 250))
        assertEquals(216_000, HiddenPlayerLogic.tickLive(215_900, 216_000, 500))
        val clock = PlaybackProgressClock(nowMs = { 1_000L })
        clock.resync(positionMs = 1_200, durationMs = 216_000, playing = true, nowMs = 1_000L)
        assertEquals(1_550, clock.position(1_350L))
        clock.resync(positionMs = 4_000, durationMs = 216_000, playing = true, nowMs = 2_000L)
        assertEquals(4_000, clock.position(2_000L))
    }

    @Test
    fun demoTickCapsAtDuration() {
        assertEquals(208_000, HiddenPlayerLogic.tickDemo(207_800, 208_000))
        assertEquals("PLAY", HiddenPlayerLogic.statusLabel(true, "PLAY", "PAUSE"))
        assertEquals("PAUSE", HiddenPlayerLogic.statusLabel(false, "PLAY", "PAUSE"))
    }

    @Test
    fun vinylHoldsAngleWhenPausedAndAdvancesWhenPlaying() {
        assertEquals(40f, VinylSpin.angle(40f, spinning = false, elapsedMs = 2_000), 0.01f)
        assertEquals(180f, VinylSpin.angle(0f, spinning = true, elapsedMs = 1_600), 0.01f)
        assertEquals(350L, VinylSpin.SCAN_SUCCESS_MS)
    }

    @Test
    fun playPlannerPrefersLiveRemoteThenReconnectThenWake() {
        assertEquals(PlaybackStartPlan.PLAY_ON_REMOTE, SpotifyPlayPlanner.plan(true, true))
        assertEquals(PlaybackStartPlan.RECONNECT_THEN_PLAY, SpotifyPlayPlanner.plan(false, true))
        assertEquals(PlaybackStartPlan.WAKE_SPOTIFY_AND_PLAY, SpotifyPlayPlanner.plan(false, false))
    }
}
