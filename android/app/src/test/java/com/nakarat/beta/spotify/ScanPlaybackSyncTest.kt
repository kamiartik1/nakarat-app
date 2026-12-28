package com.nakarat.beta.spotify

import com.nakarat.beta.player.PlaybackTiming
import com.nakarat.beta.player.ScanPlaybackController
import com.nakarat.beta.player.ScanScreen
import com.nakarat.beta.qr.ScanDebouncer
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScanPlaybackSyncTest {
    private val trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private val trackB = "11dFghVXANMlKmJXsNCbNl"

    @Test
    fun sameCardRescanSeeksToStartAndUIMatchesSpotify() = runBlocking {
        val session = playingSession()
        delay(400)
        assertTrue(session.fake.currentPositionMs() > 200)
        session.controller.leavePlayer(toScanner = true)
        session.controller.handleScan(url(trackA))
        assertEquals("spotify:track:$trackA", session.fake.currentURI)
        assertTrue(session.fake.currentPositionMs() < 1_500)
        assertTrue(abs(session.controller.player.progressMs - session.fake.currentPositionMs()) < 1_500)
        assertEquals(216_000, session.controller.player.durationMs)
        assertTrue(PlaybackDiagnostics.text().contains("scan same track restart"))
    }

    @Test
    fun differentCardScanSwitchesTrack() = runBlocking {
        val session = playingSession()
        delay(300)
        session.controller.leavePlayer(toScanner = true)
        session.controller.handleScan(url(trackB))
        assertEquals("spotify:track:$trackB", session.fake.currentURI)
        assertTrue(session.fake.currentPositionMs() < 2_000)
        assertTrue(session.controller.player.progressMs < 2_500)
        assertNull(session.controller.error)
    }

    @Test
    fun outOfOrderOldTrackCallbackDoesNotConfirmTheNewScan() = runBlocking {
        val session = playingSession()
        session.controller.leavePlayer(toScanner = true)
        session.fake.emitPreviousTrackFirst = true
        session.controller.handleScan(url(trackB))
        assertEquals("spotify:track:$trackB", session.fake.currentURI)
        assertTrue(session.remote.isPlayingRequestedTrack)
        assertNull(session.controller.error)
        assertTrue(session.controller.player.progressMs < 3_000)
    }

    @Test
    fun resumeAnchorsToSpotifyPositionWithoutPauseExtrapolation() = runBlocking {
        val session = playingSession()
        delay(300)
        session.remote.pause()
        val pausedAt = session.fake.currentPositionMs()
        delay(1_200)
        session.remote.resume()
        session.remote.refreshSnapshot()
        assertTrue(kotlin.math.abs(session.remote.snapshot.value.progressMs - session.fake.currentPositionMs()) < 800)
        assertTrue(kotlin.math.abs(session.remote.snapshot.value.progressMs - pausedAt) < 1_200)
    }

    @Test
    fun droppedPlayCallDoesNotShowAFakeRestart() = runBlocking {
        val session = playingSession()
        delay(300)
        val positionBefore = session.fake.currentPositionMs()
        session.controller.leavePlayer(toScanner = true)
        session.fake.dropPlayCalls = true
        session.controller.handleScan(url(trackB))
        assertEquals("spotify:track:$trackA", session.fake.currentURI)
        assertTrue(session.fake.currentPositionMs() >= positionBefore)
        assertNotNull(session.controller.error)
        assertFalse(session.remote.isPlayingRequestedTrack)
    }

    private data class Session(
        val fake: FakeSpotifyTransport,
        val remote: SpotifyRemote,
        val controller: ScanPlaybackController,
    )

    private suspend fun playingSession(): Session {
        val fake = FakeSpotifyTransport().apply { accessToken = "saved-token" }
        val remote = SpotifyRemote(fake, PlaybackTiming.testing, "saved-token")
        val controller = ScanPlaybackController(remote, ScanDebouncer())
        controller.screen = ScanScreen.SCANNER
        fake.connect()
        controller.handleScan(url(trackA))
        assertEquals(ScanScreen.PLAYER, controller.screen)
        assertNull(controller.error)
        return Session(fake, remote, controller)
    }

    private fun url(track: String) = "https://open.spotify.com/track/$track"
}
