package com.nakarat.beta.rules

import android.content.Intent
import com.nakarat.beta.player.PlaybackTiming
import com.nakarat.beta.spotify.FakeSpotifyTransport
import com.nakarat.beta.spotify.SpotifyRemote
import com.nakarat.beta.ui.EnglishCopy
import com.nakarat.beta.ui.TurkishCopy
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DetailedRulesTest {
    @Test
    fun rulesUrlConstant() {
        assertEquals("https://nakarat-6317.apps.grok.bot/nasil-oynanir", DetailedRules.URL)
    }

    @Test
    fun copyMatchesTheSharedWording() {
        assertEquals("Detaylı kuralları oku", TurkishCopy.readFullRules)
        assertEquals("Read the full rules", EnglishCopy.readFullRules)
        assertEquals("Kurallar", TurkishCopy.homeRulesLink)
        assertEquals("Rules", EnglishCopy.homeRulesLink)
        assertEquals("Detaylı Kurallar", TurkishCopy.fullRules)
        assertEquals("Full Rules", EnglishCopy.fullRules)
    }

    @Test
    fun openerLaunchesTheRulesUrl() {
        val context = RuntimeEnvironment.getApplication()
        DetailedRules.open(context)
        val started = shadowOf(context).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(DetailedRules.URL, started.dataString)
    }

    @Test
    fun openingRulesFromThePlayerDoesNotPauseOrDisconnect() = runBlocking {
        val fake = FakeSpotifyTransport().apply {
            isKilled = false
            accessToken = "saved-token"
        }
        val remote = SpotifyRemote(
            transport = fake,
            timing = PlaybackTiming.testing,
            accessToken = "saved-token",
        )
        fake.connect()
        remote.play("4cOdK2wGLETKBW3PvgPWqT")
        delay(200)
        assertTrue(fake.isConnected)
        assertFalse(fake.isPaused)
        val pausesBefore = fake.pauseCount

        // Custom Tabs backgrounds the process. The rules hold must keep App Remote up.
        remote.holdConnectionForRules(true)
        remote.appWentBackground()

        assertEquals(pausesBefore, fake.pauseCount)
        assertTrue(fake.isConnected)
        assertFalse(fake.isPaused)

        remote.holdConnectionForRules(false)
        remote.appBecameActive()
        assertTrue(fake.isConnected)
        assertEquals(pausesBefore, fake.pauseCount)
        assertFalse(fake.isPaused)
    }
}
