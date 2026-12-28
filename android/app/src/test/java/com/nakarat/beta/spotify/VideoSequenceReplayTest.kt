package com.nakarat.beta.spotify

import com.nakarat.beta.player.PlaybackTiming
import com.nakarat.beta.player.ScanPlaybackController
import com.nakarat.beta.player.ScanScreen
import com.nakarat.beta.player.VinylSpin
import com.nakarat.beta.qr.ScanDebouncer
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** Android equivalent of the v1.0.10 screen-recording replay. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VideoSequenceReplayTest {
    private val trackA = "4cOdK2wGLETKBW3PvgPWqT"
    private val trackB = "11dFghVXANMlKmJXsNCbNl"
    private val trackC = "7ouMYWpwJ422jRcDASZB7P"

    @Test
    fun videoSequenceReplayKeepsPlayerSyncedWithSpotify() = runBlocking {
        val fake = FakeSpotifyTransport().apply {
            accessToken = "saved-token"
            statePublishDelayMs = 60
            emitPreviousTrackFirst = true
            durationDelayMs = 200
        }
        val remote = SpotifyRemote(fake, PlaybackTiming.testing, "saved-token")
        val controller = ScanPlaybackController(remote, ScanDebouncer())
        controller.screen = ScanScreen.SCANNER
        fake.connect()

        var scanAccepted = false
        controller.handleScan(url(trackA)) { scanAccepted = true }
        assertTrue(scanAccepted)
        assertEquals(ScanScreen.PLAYER, controller.screen)
        assertEquals("spotify:track:$trackA", fake.currentURI)
        assertTrue(controller.player.isPlaying)
        assertEquals(216_000, controller.player.durationMs)
        assertEquals(350L, VinylSpin.SCAN_SUCCESS_MS)

        fake.jumpPlayback(17_000)
        remote.refreshSnapshot()
        controller.syncFromRemote()
        remote.pause()
        controller.syncFromRemote()
        val pausedAt = controller.player.progressMs
        assertTrue(pausedAt >= 16_500)
        assertTrue(pausedAt < 19_000)
        assertFalse(controller.player.isPlaying)
        assertEquals(40f, VinylSpin.angle(40f, spinning = false, elapsedMs = 2_000), 0.01f)

        remote.resume()
        remote.refreshSnapshot()
        controller.syncFromRemote()
        assertTrue(controller.player.isPlaying)
        assertTrue(abs(controller.player.progressMs - pausedAt) < 1_200)
        assertTrue(abs(controller.player.progressMs - fake.currentPositionMs()) < 1_000)
        assertTrue(VinylSpin.angle(0f, spinning = true, elapsedMs = 1_600) > 0f)

        controller.leavePlayer(toScanner = true)
        scanAccepted = false
        controller.handleScan(url(trackA)) { scanAccepted = true }
        assertTrue(scanAccepted)
        assertEquals("spotify:track:$trackA", fake.currentURI)
        assertTrue(fake.currentPositionMs() < 1_500)
        assertTrue(controller.player.progressMs < 2_000)
        assertTrue(abs(controller.player.progressMs - fake.currentPositionMs()) < 1_200)
        assertEquals(216_000, controller.player.durationMs)

        controller.leavePlayer(toScanner = true)
        controller.handleScan(url(trackB))
        assertEquals("spotify:track:$trackB", fake.currentURI)
        assertTrue(fake.currentPositionMs() < 2_000)
        assertTrue(controller.player.progressMs < 2_500)
        assertEquals(216_000, controller.player.durationMs)
        assertNull(controller.error)

        remote.pause()
        controller.syncFromRemote()
        val pausedB = controller.player.progressMs
        assertFalse(controller.player.isPlaying)
        remote.resume()
        remote.refreshSnapshot()
        controller.syncFromRemote()
        assertTrue(abs(controller.player.progressMs - pausedB) < 1_200)

        controller.leavePlayer(toScanner = true)
        controller.handleScan(url(trackC))
        assertEquals("spotify:track:$trackC", fake.currentURI)
        assertNotEquals("spotify:track:$trackA", fake.currentURI)
        assertTrue(remote.isPlayingRequestedTrack)
        assertTrue(controller.player.progressMs < 2_500)
        assertTrue(controller.player.isPlaying)
        assertNull(controller.error)
        delay(20)
    }

    private fun url(track: String) = "https://open.spotify.com/track/$track"
}
