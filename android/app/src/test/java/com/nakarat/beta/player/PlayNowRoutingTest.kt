package com.nakarat.beta.player

import com.nakarat.beta.qr.ScanDebouncer
import com.nakarat.beta.spotify.FakeSpotifyTransport
import com.nakarat.beta.spotify.PlaybackDiagnostics
import com.nakarat.beta.spotify.SpotifyRemote
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayNowRoutingTest {
    private val trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private val trackB = "11dFghVXANMlKmJXsNCbNl"

    @Test
    fun routingDecisionUsesLivePlayerState() {
        assertEquals(PlayNowRoute.SCANNER, PlayNowRouting.route(LivePlaybackReading.disconnected))
        assertEquals(
            PlayNowRoute.SCANNER,
            PlayNowRouting.route(LivePlaybackReading(true, "", true, 0, 0)),
        )
        assertEquals(
            PlayNowRoute.PLAYER,
            PlayNowRouting.route(LivePlaybackReading(true, "spotify:track:$trackA", false, 12_000, 208_000)),
        )
        assertEquals(
            PlayNowRoute.PLAYER,
            PlayNowRouting.route(LivePlaybackReading(true, "spotify:track:$trackA", true, 12_000, 208_000)),
        )
        assertEquals(
            PlayNowRoute.SCANNER,
            PlayNowRouting.route(LivePlaybackReading(true, "spotify:track:$trackA", true, 208_000, 208_000)),
        )
        assertTrue(
            PlayNowRouting.logLine(LivePlaybackReading(true, "spotify:track:$trackA", false, 4_000, 208_000))
                .contains("route=player"),
        )
    }

    @Test
    fun playThenLeaveThenReadStillShowsTheLoadedTrackWithoutANewPlay() = runBlocking {
        val session = playingSession()
        delay(300)
        val playsBefore = session.fake.playURIs.size
        val progressBefore = session.fake.currentPositionMs()
        session.controller.leavePlayer(toScanner = false)

        val reading = session.remote.readLivePlayback()
        PlaybackDiagnostics.record(PlayNowRouting.logLine(reading))

        assertEquals(PlayNowRoute.PLAYER, PlayNowRouting.route(reading))
        assertFalse(reading.isPaused)
        assertEquals(playsBefore, session.fake.playURIs.size)
        assertTrue(reading.positionMs >= progressBefore)
        assertTrue(PlaybackDiagnostics.text().contains("play now route=player"))
    }

    @Test
    fun pauseThenLeaveKeepsThePausedPosition() = runBlocking {
        val session = playingSession()
        session.remote.pause()
        val pausedAt = session.fake.currentPositionMs()
        session.controller.leavePlayer(toScanner = false)

        val reading = session.remote.readLivePlayback()

        assertEquals(PlayNowRoute.PLAYER, PlayNowRouting.route(reading))
        assertTrue(reading.isPaused)
        assertEquals(pausedAt, reading.positionMs)
        session.remote.resume()
        assertFalse(session.fake.isPaused)
        assertEquals(1, session.fake.playURIs.size)
    }

    @Test
    fun finishedTrackRoutesToTheScanner() = runBlocking {
        val session = playingSession()
        session.fake.finishTrack()
        session.controller.leavePlayer(toScanner = false)

        val reading = session.remote.readLivePlayback()

        assertEquals(PlayNowRoute.SCANNER, PlayNowRouting.route(reading))
        assertEquals("finished", PlayNowRouting.reason(reading))
    }

    @Test
    fun scanNextAfterResumePlaysTheNewSong() = runBlocking {
        val session = playingSession()
        session.controller.leavePlayer(toScanner = false)
        val reading = session.remote.readLivePlayback()
        assertEquals(PlayNowRoute.PLAYER, PlayNowRouting.route(reading))

        session.controller.leavePlayer(toScanner = true)
        session.controller.handleScan("https://open.spotify.com/track/$trackB")

        assertEquals("spotify:track:$trackB", session.fake.currentURI)
        assertEquals("spotify:track:$trackB", session.fake.playURIs.last())
        assertTrue(session.fake.currentPositionMs() < 2_000)
    }

    @Test
    fun backgroundAndForegroundStillReadsTheLoadedTrack() = runBlocking {
        val session = playingSession()
        session.controller.leavePlayer(toScanner = false)
        session.remote.appWentBackground()
        assertFalse(session.fake.isConnected)
        session.remote.appBecameActive()
        waitUntil { session.fake.isConnected }

        val reading = session.remote.readLivePlayback()

        assertEquals(PlayNowRoute.PLAYER, PlayNowRouting.route(reading))
        assertFalse(reading.isPaused)
        assertEquals(1, session.fake.playURIs.size)
    }

    @Test
    fun freshStartRoutesToTheScanner() = runBlocking {
        val fake = FakeSpotifyTransport().apply { accessToken = "saved-token" }
        val remote = SpotifyRemote(fake, PlaybackTiming.testing, "saved-token")
        fake.connect()

        val reading = remote.readLivePlayback()

        assertEquals(PlayNowRoute.SCANNER, PlayNowRouting.route(reading))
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
        controller.handleScan("https://open.spotify.com/track/$trackA")
        assertEquals(ScanScreen.PLAYER, controller.screen)
        assertFalse(fake.isPaused)
        return Session(fake, remote, controller)
    }

    private suspend fun waitUntil(predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 2_000
        while (!predicate() && System.currentTimeMillis() < deadline) {
            delay(20)
        }
    }
}
