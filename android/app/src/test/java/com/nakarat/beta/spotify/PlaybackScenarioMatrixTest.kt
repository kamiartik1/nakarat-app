package com.nakarat.beta.spotify

import com.nakarat.beta.data.ScanError
import com.nakarat.beta.player.HiddenPlayerLogic
import com.nakarat.beta.player.PlaybackObservation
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

/** Same scan-to-play matrix as the iPhone fake App Remote tests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackScenarioMatrixTest {
    private val trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private val trackB = "11dFghVXANMlKmJXsNCbNl"
    private val trackC = "7ouMYWpwJ422jRcDASZB7P"

    @Test
    fun coldStartWithSpotifyKilledWakesAndPlays() = runBlocking {
        val session = session(killed = true)
        session.controller.handleScan(url(trackA))
        assertPlaying(session, trackA)
        assertEquals(listOf("spotify:track:$trackA"), session.fake.authorizeURIs)
        assertEquals("spotify:track:$trackA", session.fake.playURIs.last())
    }

    @Test
    fun warmStartPlaysWithoutWakingSpotify() = runBlocking {
        val session = connectedSession()
        session.controller.handleScan(url(trackA))
        assertPlaying(session, trackA)
        assertTrue(session.fake.authorizeURIs.isEmpty())
        assertEquals(listOf("spotify:track:$trackA"), session.fake.playURIs)
    }

    @Test
    fun scanStartsPlaybackWithNoExtraAction() = runBlocking {
        val session = connectedSession()
        session.controller.handleScan(url(trackA))
        assertEquals(ScanScreen.PLAYER, session.controller.screen)
        assertPlaying(session, trackA)
    }

    @Test
    fun pauseStopsPlaybackAndProgress() = runBlocking {
        val session = playingSession()
        session.remote.pause()
        session.controller.syncFromRemote()
        assertTrue(session.fake.isPaused)
        assertFalse(session.remote.snapshot.value.isPlaying)
        assertTrue(session.fake.pauseCount >= 1)
        val pausedAt = session.remote.snapshot.value.progressMs
        delay(400)
        session.remote.tickProgress()
        assertEquals(pausedAt, session.remote.snapshot.value.progressMs)
    }

    @Test
    fun resumeContinuesPlaybackAndProgress() = runBlocking {
        val session = playingSession()
        session.remote.pause()
        val pausedAt = session.remote.snapshot.value.progressMs
        session.remote.resume()
        delay(400)
        session.remote.tickProgress()
        assertFalse(session.fake.isPaused)
        assertTrue(session.remote.snapshot.value.isPlaying)
        assertTrue(session.fake.resumeCount >= 1)
        assertTrue(session.remote.snapshot.value.progressMs > pausedAt)
    }

    @Test
    fun pauseThenScanNewCardPlaysTheNewTrack() = runBlocking {
        val session = playingSession()
        session.remote.pause()
        session.controller.leavePlayer(toScanner = true)
        session.controller.handleScan(url(trackB))
        assertPlaying(session, trackB)
        assertEquals("spotify:track:$trackB", session.fake.playURIs.last())
    }

    @Test
    fun rapidDoubleScanKeepsTheFirstCard() = runBlocking {
        val session = connectedSession()
        session.controller.handleScan(url(trackA))
        session.controller.handleScan(url(trackB))
        assertPlaying(session, trackA)
        assertEquals(listOf("spotify:track:$trackA"), session.fake.playURIs)
    }

    @Test
    fun scanningTheSameCardTwicePlaysItAgain() = runBlocking {
        val session = playingSession()
        delay(300)
        assertTrue(session.fake.currentPositionMs() > 0)
        session.controller.leavePlayer(toScanner = true)
        session.controller.handleScan(url(trackA))
        assertPlaying(session, trackA)
        assertEquals(2, session.fake.playURIs.count { it == "spotify:track:$trackA" })
        assertTrue(session.controller.player.progressMs < 1_500)
    }

    @Test
    fun scanningTenCardsInARowPlaysEachNewTrack() = runBlocking {
        val session = connectedSession()
        val tracks = (0 until 10).map { "card%02dxxxxxxxxxxxxxxxx".format(it) }
        tracks.forEachIndexed { index, track ->
            session.controller.screen = ScanScreen.SCANNER
            session.controller.debouncer.reset()
            session.controller.handleScan(url(track))
            assertPlaying(session, track)
            if (index < tracks.lastIndex) {
                session.controller.leavePlayer(toScanner = true)
            }
        }
        assertEquals(10, session.fake.playURIs.size)
        assertEquals("spotify:track:${tracks.last()}", session.fake.currentURI)
    }

    @Test
    fun progressAdvancesStopsOnPauseAndResetsOnNewTrack() = runBlocking {
        val session = playingSession()
        val started = session.remote.snapshot.value.progressMs
        delay(500)
        session.remote.tickProgress()
        assertTrue(session.remote.snapshot.value.progressMs > started)

        session.remote.pause()
        val pausedAt = session.remote.snapshot.value.progressMs
        delay(300)
        session.remote.tickProgress()
        assertEquals(pausedAt, session.remote.snapshot.value.progressMs)

        session.controller.leavePlayer(toScanner = true)
        session.controller.handleScan(url(trackB))
        assertPlaying(session, trackB)
        assertTrue(session.remote.snapshot.value.progressMs < 1_500)
    }

    @Test
    fun timerShowsTheRealTrackDuration() = runBlocking {
        val session = playingSession()
        assertEquals(216_000, session.remote.snapshot.value.durationMs)
        assertEquals("3:36", HiddenPlayerLogic.formatTime(session.remote.snapshot.value.durationMs))
    }

    @Test
    fun reconnectMidSongThenPauseResumeAndRescan() = runBlocking {
        val session = playingSession()
        session.remote.appWentBackground()
        assertFalse(session.fake.isConnected)
        session.remote.appBecameActive()
        waitUntil { session.fake.isConnected && session.remote.isPlayingRequestedTrack }

        session.remote.pause()
        assertTrue(session.fake.isPaused)
        session.remote.resume()
        assertFalse(session.fake.isPaused)

        session.controller.leavePlayer(toScanner = true)
        session.controller.handleScan(url(trackC))
        assertPlaying(session, trackC)
    }

    @Test
    fun backgroundMidSongThenReturnKeepsPlayback() = runBlocking {
        val session = playingSession()
        session.remote.appWentBackground()
        assertFalse(session.fake.isConnected)
        session.remote.appBecameActive()
        waitUntil { session.fake.isConnected && session.remote.snapshot.value.isPlaying }
        session.remote.refreshSnapshot()
        assertEquals("spotify:track:$trackA", session.fake.currentURI)
        assertFalse(session.fake.isPaused)
        assertTrue(session.remote.snapshot.value.durationMs > 0)
    }

    @Test
    fun leavingThePlayerAndComingBackCanScanAgain() = runBlocking {
        val session = playingSession()
        session.controller.leavePlayer(toScanner = true)
        assertEquals(ScanScreen.SCANNER, session.controller.screen)
        session.controller.handleScan(url(trackB))
        assertPlaying(session, trackB)
    }

    @Test
    fun errorBannerAppearsOnlyOnRealFailureAndClearsOnSuccess() = runBlocking {
        val failingFake = FakeSpotifyTransport().apply {
            isKilled = true
            isInstalled = false
            accessToken = "saved-token"
        }
        val failingRemote = remote(failingFake)
        val failing = ScanPlaybackController(failingRemote, ScanDebouncer())
        failing.screen = ScanScreen.SCANNER
        failing.handleScan(url(trackA))
        assertNotNull(failing.error)
        assertFalse(failingRemote.isPlayingRequestedTrack)

        val session = playingSession()
        session.controller.error = ScanError.PLAYBACK_FAILED
        session.fake.publishCurrentState()
        session.controller.syncFromRemote()
        assertNull(session.controller.error)
        assertTrue(session.controller.player.isPlaying)
    }

    @Test
    fun delayedPlayStartStillConfirmsPlayback() = runBlocking {
        val session = connectedSession()
        session.fake.playStartDelayMs = 200
        session.controller.handleScan(url(trackA))
        assertPlaying(session, trackA)
        assertNull(session.controller.error)
    }

    @Test
    fun lateDuplicateAndOutOfOrderPlayerStateDoesNotRewindTheNewCard() = runBlocking {
        val session = playingSession()
        session.controller.leavePlayer(toScanner = true)
        session.controller.handleScan(url(trackB))
        assertPlaying(session, trackB)

        session.fake.emit(
            PlaybackObservation(
                trackURI = "spotify:track:$trackA",
                isPaused = false,
                positionMs = 40_000,
                durationMs = 216_000,
            ),
        )
        session.fake.duplicatePlayerState = true
        session.fake.publishCurrentState()
        session.fake.emit(
            PlaybackObservation(
                trackURI = "spotify:track:$trackB",
                isPaused = true,
                positionMs = 0,
                durationMs = 216_000,
            ),
        )
        session.remote.refreshSnapshot()
        session.controller.syncFromRemote()

        assertEquals("spotify:track:$trackB", session.fake.currentURI)
        assertFalse(session.fake.isPaused)
        assertTrue(session.remote.snapshot.value.isPlaying)
        assertNull(session.controller.error)
    }

    @Test
    fun delayedPlayerStateStillFillsDuration() = runBlocking {
        val session = connectedSession()
        session.fake.suppressPlayerState = true
        session.controller.handleScan(url(trackA))
        assertEquals(ScanScreen.PLAYER, session.controller.screen)
        assertTrue(session.controller.player.isPlaying)

        session.fake.suppressPlayerState = false
        session.fake.publishCurrentState()
        session.remote.refreshSnapshot()
        session.controller.syncFromRemote()
        assertEquals(216_000, session.controller.player.durationMs)
    }

    @Test
    fun connectionDropDuringPlayReconnectsOnTheNextScan() = runBlocking {
        val session = playingSession()
        session.fake.disconnect()
        assertFalse(session.fake.isConnected)
        session.controller.leavePlayer(toScanner = true)
        session.controller.handleScan(url(trackB))
        assertPlaying(session, trackB)
        assertTrue(session.fake.isConnected)
    }

    @Test
    fun relinkedTrackURIStillShowsDurationAndKeepsPlaying() = runBlocking {
        val session = connectedSession()
        session.fake.reportedURIOverride = "spotify:track:7ouMYWpwJ422jRcDASZB7P"
        session.controller.handleScan(url(trackA))
        assertEquals(ScanScreen.PLAYER, session.controller.screen)
        assertNull(session.controller.error)
        assertTrue(session.controller.player.isPlaying)
        session.remote.refreshSnapshot()
        session.controller.syncFromRemote()
        assertEquals(216_000, session.controller.player.durationMs)
        delay(400)
        session.remote.tickProgress()
        assertTrue(session.remote.snapshot.value.isPlaying)
        assertTrue(session.remote.snapshot.value.progressMs > 0)
        assertNull(session.controller.error)
    }

    @Test
    fun delayedDurationIsAppliedWhenItArrives() = runBlocking {
        val session = connectedSession()
        session.fake.durationDelayMs = 250
        session.controller.handleScan(url(trackA))
        delay(400)
        session.remote.refreshSnapshot()
        session.controller.syncFromRemote()
        assertEquals(216_000, session.controller.player.durationMs)
        assertTrue(session.controller.player.isPlaying)
        assertNull(session.controller.error)
    }

    @Test
    fun briefPausedStateAfterPlayDoesNotPauseOrShowError() = runBlocking {
        val session = connectedSession()
        session.fake.pausedAfterPlayMs = 150
        session.controller.handleScan(url(trackA))
        assertTrue(session.controller.player.isPlaying)
        assertNull(session.controller.error)
        assertEquals(0, session.fake.pauseCount)
    }

    @Test
    fun previousTrackStateBeforeRelinkedPlayStillConfirms() = runBlocking {
        val session = playingSession()
        session.controller.leavePlayer(toScanner = true)
        session.fake.emitPreviousTrackFirst = true
        session.fake.reportedURIOverride = "spotify:track:7ouMYWpwJ422jRcDASZB7P"
        session.controller.handleScan(url(trackB))
        assertEquals("spotify:track:$trackB", session.fake.playURIs.last())
        assertTrue(session.controller.player.isPlaying)
        assertNull(session.controller.error)
    }

    @Test
    fun scannerClearsPlaybackErrorBanner() = runBlocking {
        val session = playingSession()
        session.controller.error = ScanError.PLAYBACK_FAILED
        session.controller.leavePlayer(toScanner = true)
        assertEquals(ScanScreen.SCANNER, session.controller.screen)
        assertNull(session.controller.error)
    }

    @Test
    fun subscribeHappensOncePerConnection() = runBlocking {
        val session = playingSession()
        val first = session.fake.subscribeCount
        session.remote.refreshSnapshot()
        session.remote.refreshSnapshot()
        assertEquals(first, session.fake.subscribeCount)

        session.remote.appWentBackground()
        session.remote.appBecameActive()
        waitUntil { session.fake.isConnected && session.fake.subscribeCount == first + 1 }
        assertEquals(first + 1, session.fake.subscribeCount)
    }

    private data class Session(
        val fake: FakeSpotifyTransport,
        val remote: SpotifyRemote,
        val controller: ScanPlaybackController,
    )

    private fun session(killed: Boolean): Session {
        val fake = FakeSpotifyTransport().apply {
            isKilled = killed
            accessToken = "saved-token"
        }
        val remote = remote(fake)
        val controller = ScanPlaybackController(remote, ScanDebouncer())
        controller.demoMode = false
        controller.screen = ScanScreen.SCANNER
        return Session(fake, remote, controller)
    }

    private fun connectedSession(): Session {
        val session = session(killed = false)
        session.fake.connect()
        return session
    }

    private suspend fun playingSession(): Session {
        val session = connectedSession()
        session.controller.handleScan(url(trackA))
        assertPlaying(session, trackA)
        return session
    }

    private fun remote(fake: FakeSpotifyTransport) = SpotifyRemote(
        transport = fake,
        timing = PlaybackTiming.testing,
        accessToken = "saved-token",
    )

    private fun url(track: String) = "https://open.spotify.com/track/$track"

    private fun assertPlaying(session: Session, track: String) {
        assertEquals(ScanScreen.PLAYER, session.controller.screen)
        assertNull(session.controller.error)
        assertEquals("spotify:track:$track", session.fake.currentURI)
        assertFalse(session.fake.isPaused)
        assertTrue(session.remote.snapshot.value.isPlaying)
        assertTrue(session.controller.player.isPlaying)
    }

    private suspend fun waitUntil(predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 2_000
        while (!predicate() && System.currentTimeMillis() < deadline) {
            delay(20)
        }
        assertTrue(predicate())
    }
}
