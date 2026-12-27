package com.nakarat.beta.spotify

import com.nakarat.beta.player.ColdStartPlaybackMachine
import com.nakarat.beta.player.PlaybackPhase
import com.nakarat.beta.player.PlaybackTiming
import com.nakarat.beta.player.ScanPlaybackController
import com.nakarat.beta.player.ScanScreen
import com.nakarat.beta.qr.ScanDebouncer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeSpotifyPlaybackTest {
    private val trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private val trackB = "11dFghVXANMlKmJXsNCbNl"

    @Test
    fun coldStartWakesKilledSpotifyAndPlaysScannedTrack() = runBlocking {
        val fake = killedFake()
        val remote = remote(fake)

        remote.play(trackA)

        assertEquals(listOf("spotify:track:$trackA"), fake.authorizeURIs)
        assertFalse(fake.isKilled)
        assertTrue(fake.isConnected)
        assertEquals("spotify:track:$trackA", fake.currentURI)
        assertFalse(fake.isPaused)
        assertTrue(remote.snapshot.value.isPlaying)
        assertTrue(remote.isPlayingRequestedTrack)
        assertEquals(PlaybackPhase.PLAYING, remote.phase.value)
        assertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(remote.phase.value))
    }

    @Test
    fun coldStartScanDoesNotShowPlaybackError() = runBlocking {
        val fake = killedFake()
        val remote = remote(fake)
        val controller = ScanPlaybackController(remote, ScanDebouncer())
        controller.demoMode = false
        controller.screen = ScanScreen.SCANNER

        controller.handleScan("https://open.spotify.com/track/$trackA")

        assertEquals(ScanScreen.PLAYER, controller.screen)
        assertNull(controller.error)
        assertTrue(controller.player.isPlaying)
        assertEquals(listOf("spotify:track:$trackA"), fake.authorizeURIs)
    }

    @Test
    fun connectFailingTwiceThenSucceedingPlaysWithoutWaking() = runBlocking {
        val fake = FakeSpotifyTransport().apply {
            isKilled = false
            connectFailuresRemaining = 2
            accessToken = "saved-token"
        }
        val remote = remote(fake)

        remote.play(trackA)

        assertTrue(fake.authorizeURIs.isEmpty())
        assertTrue(fake.connectCount >= 3)
        assertEquals(listOf("spotify:track:$trackA"), fake.playURIs)
        assertTrue(remote.snapshot.value.isPlaying)
        assertTrue(remote.isPlayingRequestedTrack)
    }

    @Test
    fun playCallbackErrorStillShowsPlayingWhenRequestedTrackIsPlaying() = runBlocking {
        val fake = connectedFake()
        fake.playCallbackFails = true
        val remote = remote(fake)
        fake.connect()

        remote.play(trackA)

        assertEquals("spotify:track:$trackA", fake.currentURI)
        assertFalse(fake.isPaused)
        assertTrue(remote.snapshot.value.isPlaying)
        assertTrue(remote.isPlayingRequestedTrack)
        assertEquals(PlaybackPhase.PLAYING, remote.phase.value)
    }

    @Test
    fun backgroundAndForegroundMidPlayKeepsRequestedTrackPlaying() = runBlocking {
        val fake = connectedFake()
        val remote = remote(fake)
        fake.connect()
        remote.play(trackA)

        remote.appWentBackground()
        assertFalse(fake.isConnected)

        remote.appBecameActive()
        val deadline = System.currentTimeMillis() + 1_000
        while (!remote.snapshot.value.isPlaying && System.currentTimeMillis() < deadline) {
            delay(20)
        }

        assertTrue(fake.isConnected)
        assertEquals("spotify:track:$trackA", fake.currentURI)
        assertFalse(fake.isPaused)
        assertTrue(remote.isPlayingRequestedTrack)
    }

    @Test
    fun rapidDoubleScanStartsOnlyTheFirstPlay() = runBlocking {
        val fake = connectedFake()
        val remote = remote(fake)
        fake.connect()
        val controller = ScanPlaybackController(remote, ScanDebouncer())
        controller.demoMode = false
        controller.screen = ScanScreen.SCANNER

        val first = async(start = CoroutineStart.UNDISPATCHED) {
            controller.handleScan("https://open.spotify.com/track/$trackA")
        }
        controller.handleScan("https://open.spotify.com/track/$trackB")
        first.await()

        assertEquals(ScanScreen.PLAYER, controller.screen)
        assertNull(controller.error)
        assertEquals(listOf("spotify:track:$trackA"), fake.playURIs)
        assertEquals("spotify:track:$trackA", fake.currentURI)
        assertTrue(fake.authorizeURIs.isEmpty())
    }

    @Test
    fun secondScanWhileConnectedPlaysImmediately() = runBlocking {
        val fake = connectedFake()
        val remote = remote(fake)
        fake.connect()

        remote.play(trackA)
        val wakesAfterFirst = fake.authorizeURIs.size
        val started = System.currentTimeMillis()
        remote.play(trackB)
        val elapsed = System.currentTimeMillis() - started

        assertEquals(wakesAfterFirst, fake.authorizeURIs.size)
        assertEquals("spotify:track:$trackB", fake.playURIs.last())
        assertEquals("spotify:track:$trackB", fake.currentURI)
        assertTrue(remote.isPlayingRequestedTrack)
        assertTrue(elapsed < 1_000)
    }

    private fun killedFake() = FakeSpotifyTransport().apply {
        isKilled = true
        accessToken = "saved-token"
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
