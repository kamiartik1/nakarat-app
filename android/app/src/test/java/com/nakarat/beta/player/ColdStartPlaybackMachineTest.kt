package com.nakarat.beta.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColdStartPlaybackMachineTest {
    @Test
    fun killedSpotifyWithTokenProbesThenWakes() {
        var phase = PlaybackPhase.IDLE
        phase = ColdStartPlaybackMachine.reduce(phase, PlaybackEvent.Scan(connected = false, hasToken = true))
        assertEquals(PlaybackPhase.PROBING_CONNECTION, phase)
        phase = ColdStartPlaybackMachine.reduce(phase, PlaybackEvent.ConnectFailed)
        assertEquals(PlaybackPhase.WAKING_SPOTIFY, phase)
        assertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
        phase = ColdStartPlaybackMachine.reduce(phase, PlaybackEvent.WakeAccepted)
        assertEquals(PlaybackPhase.WAITING_FOR_SPOTIFY_RETURN, phase)
        assertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
        phase = ColdStartPlaybackMachine.reduce(phase, PlaybackEvent.SpotifyReturned)
        assertEquals(PlaybackPhase.RECONNECTING, phase)
        phase = ColdStartPlaybackMachine.reduce(phase, PlaybackEvent.ConnectSucceeded)
        assertEquals(PlaybackPhase.CONFIRMING_PLAYBACK, phase)
        phase = ColdStartPlaybackMachine.reduce(phase, PlaybackEvent.RequestedTrackPlaying)
        assertEquals(PlaybackPhase.PLAYING, phase)
        assertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
    }

    @Test
    fun killedSpotifyWithoutTokenWakesImmediately() {
        val phase = ColdStartPlaybackMachine.reduce(
            PlaybackPhase.IDLE,
            PlaybackEvent.Scan(connected = false, hasToken = false),
        )
        assertEquals(PlaybackPhase.WAKING_SPOTIFY, phase)
    }

    @Test
    fun playCallbackErrorMovesToConfirmationRatherThanFailure() {
        var phase = ColdStartPlaybackMachine.reduce(
            PlaybackPhase.IDLE,
            PlaybackEvent.Scan(connected = true, hasToken = true),
        )
        assertEquals(PlaybackPhase.ISSUING_PLAY, phase)
        phase = ColdStartPlaybackMachine.reduce(phase, PlaybackEvent.PlayCallbackFailed)
        assertEquals(PlaybackPhase.CONFIRMING_PLAYBACK, phase)
        assertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
        phase = ColdStartPlaybackMachine.reduce(phase, PlaybackEvent.RequestedTrackPlaying)
        assertEquals(PlaybackPhase.PLAYING, phase)
    }

    @Test
    fun errorIsAllowedOnlyAfterRetriesAreExhausted() {
        var phase = PlaybackPhase.RECONNECTING
        phase = ColdStartPlaybackMachine.reduce(phase, PlaybackEvent.ConnectFailed)
        assertEquals(PlaybackPhase.RECONNECTING, phase)
        assertFalse(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
        phase = ColdStartPlaybackMachine.reduce(phase, PlaybackEvent.RetriesExhausted)
        assertEquals(PlaybackPhase.FAILED, phase)
        assertTrue(ColdStartPlaybackMachine.mayShowPlaybackError(phase))
    }
}
