package com.nakarat.beta.spotify

import com.nakarat.beta.player.PlaybackObservation
import com.nakarat.beta.player.PlaybackTiming
import com.nakarat.beta.player.ScanPlaybackController
import com.nakarat.beta.player.ScanScreen
import com.nakarat.beta.qr.ScanDebouncer
import com.nakarat.beta.ui.TurkishCopy
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewFixTest {
    private val trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private val trackB = "11dFghVXANMlKmJXsNCbNl"
    private val relink = "spotify:track:7ouMYWpwJ422jRcDASZB7P"

    @Test
    fun leaveDuringStartCancelsPlayWork() = runBlocking {
        val fake = connectedFake()
        fake.playStartDelayMs = 400
        val remote = remote(fake)
        fake.connect()
        val controller = ScanPlaybackController(remote, ScanDebouncer())
        controller.screen = ScanScreen.SCANNER

        val scan = async {
            controller.handleScan("https://open.spotify.com/track/$trackA")
        }
        delay(80)
        controller.leavePlayer(toScanner = true)
        scan.cancel()
        delay(500)

        assertEquals(ScanScreen.SCANNER, controller.screen)
        assertEquals(0, fake.pauseCount)
        assertNull(controller.error)
    }

    @Test
    fun hungPlayCallbackConfirmsFromPlayerState() = runBlocking {
        val fake = connectedFake()
        fake.playCallbackHangs = true
        val remote = remote(fake)
        fake.connect()

        remote.play(trackA)

        assertTrue(remote.snapshot.value.isPlaying)
        assertTrue(remote.isPlaybackConfirmed)
        assertEquals("spotify:track:$trackA", fake.currentURI)
    }

    @Test
    fun pauseInSpotifyAfterSettleStopsTheVinyl() = runBlocking {
        val fake = connectedFake()
        val remote = remote(fake)
        fake.connect()
        remote.play(trackA)
        assertTrue(remote.snapshot.value.isPlaying)

        delay(500)
        fake.pause()
        fake.publishCurrentState()
        delay(80)

        assertTrue(fake.isPaused)
        assertFalse(remote.snapshot.value.isPlaying)
    }

    @Test
    fun trackEndAfterSettleStopsTheVinyl() = runBlocking {
        val fake = connectedFake()
        val remote = remote(fake)
        fake.connect()
        remote.play(trackA)
        delay(500)

        fake.emit(
            PlaybackObservation(
                trackURI = "spotify:track:$trackA",
                isPaused = true,
                positionMs = 216_000,
                durationMs = 216_000,
            ),
        )
        delay(80)

        assertFalse(remote.snapshot.value.isPlaying)
        assertEquals(216_000, remote.snapshot.value.progressMs)
    }

    @Test
    fun staleProgressFromAnotherTrackIsIgnored() = runBlocking {
        val fake = connectedFake()
        val remote = remote(fake)
        fake.connect()
        remote.play(trackA)
        val duration = remote.snapshot.value.durationMs

        fake.emit(
            PlaybackObservation(
                trackURI = "spotify:track:$trackB",
                isPaused = false,
                positionMs = 90_000,
                durationMs = 120_000,
            ),
        )
        delay(80)

        assertEquals(duration, remote.snapshot.value.durationMs)
        assertTrue(remote.snapshot.value.progressMs < 5_000)
    }

    @Test
    fun skipAfterRelinkIsNotAccepted() = runBlocking {
        val fake = connectedFake()
        fake.reportedURIOverride = relink
        val remote = remote(fake)
        fake.connect()
        val failed = runCatching { remote.play(trackA) }.isFailure
        assertTrue(failed)
        assertFalse(remote.isPlayingRequestedTrack)
        val duration = remote.snapshot.value.durationMs

        fake.emit(
            PlaybackObservation(
                trackURI = "spotify:track:$trackB",
                isPaused = false,
                positionMs = 44_000,
                durationMs = 180_000,
            ),
        )
        delay(80)

        assertEquals(duration, remote.snapshot.value.durationMs)
        assertTrue(remote.snapshot.value.progressMs < 5_000)
        assertFalse(remote.isPlayingRequestedTrack)
    }

    @Test
    fun authErrorMapping() {
        assertEquals(SpotifyAuthFailure.NOT_ALLOWLISTED, SpotifyAuthErrorMapper.classify("access_denied"))
        assertEquals(SpotifyAuthFailure.NOT_ALLOWLISTED, SpotifyAuthErrorMapper.classify("unauthorized_client"))
        assertEquals(SpotifyAuthFailure.NOT_ALLOWLISTED, SpotifyAuthErrorMapper.classify("User is not registered"))
        assertEquals(SpotifyAuthFailure.NOT_ALLOWLISTED, SpotifyAuthErrorMapper.classify("development mode"))
        assertEquals(SpotifyAuthFailure.PREMIUM_REQUIRED, SpotifyAuthErrorMapper.classify("PREMIUM_REQUIRED"))
        assertEquals(SpotifyAuthFailure.PREMIUM_REQUIRED, SpotifyAuthErrorMapper.classify("Need Spotify Premium"))
        assertEquals(SpotifyAuthFailure.SPOTIFY_MISSING, SpotifyAuthErrorMapper.classify("AUTHENTICATION_SERVICE_UNAVAILABLE"))
        assertEquals(SpotifyAuthFailure.SPOTIFY_MISSING, SpotifyAuthErrorMapper.classify("not installed"))
        assertEquals(SpotifyAuthFailure.GENERIC, SpotifyAuthErrorMapper.classify("Unknown error"))
        assertEquals(SpotifyAuthFailure.GENERIC, SpotifyAuthErrorMapper.classify("NO_CALLER_ERROR"))
        assertEquals(SpotifyAuthFailure.SPOTIFY_MISSING, SpotifyAuthErrorMapper.classify(null, spotifyInstalled = false))
        assertEquals(
            "Bu Spotify hesabı henüz Nakarat beta listesinde değil.",
            TurkishCopy.notAllowlisted,
        )
    }

    private fun connectedFake() = FakeSpotifyTransport().apply {
        isKilled = false
        accessToken = "saved-token"
    }

    private fun remote(fake: FakeSpotifyTransport) = SpotifyRemote(
        transport = fake,
        timing = PlaybackTiming.testing,
        accessToken = "saved-token",
    )
}
