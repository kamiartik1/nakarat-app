package com.nakarat.beta.player

import com.nakarat.beta.data.ScanError
import com.nakarat.beta.qr.QrTrackParser
import com.nakarat.beta.qr.ScanDebouncer
import com.nakarat.beta.spotify.SpotifyRemote
import com.nakarat.beta.spotify.SpotifyRemoteError
import com.nakarat.beta.spotify.SpotifyRemoteException

enum class ScanScreen {
    SCANNER,
    PLAYER,
}

/**
 * Scan-to-play session used by the Android UI and the fake-Spotify tests.
 * A scan opens the hidden player immediately, then confirms playback.
 */
class ScanPlaybackController(
    val remote: SpotifyRemote,
    val debouncer: ScanDebouncer = ScanDebouncer(),
    private val resolveTrackId: suspend (String) -> String? = { raw ->
        QrTrackParser.parseTrackId(raw)
    },
) {
    var screen: ScanScreen = ScanScreen.SCANNER
    var demoMode: Boolean = false
    var resolving: Boolean = false
    var error: ScanError? = null
    var player: HiddenPlaybackSnapshot = HiddenPlaybackSnapshot.idle
    var playInFlight: Boolean = false
        private set
    var lastTrackId: String? = null
        private set

    suspend fun handleScan(raw: String, onPlayerOpened: () -> Unit = {}) {
        if (screen != ScanScreen.SCANNER) return
        if (playInFlight) return
        if (!debouncer.tryAcquire(raw)) return
        resolveAndPlay(raw, onPlayerOpened)
    }

    fun leavePlayer(toScanner: Boolean) {
        player = HiddenPlaybackSnapshot.idle
        error = null
        screen = if (toScanner) ScanScreen.SCANNER else ScanScreen.SCANNER
        if (toScanner) debouncer.reset()
    }

    private suspend fun resolveAndPlay(raw: String, onPlayerOpened: () -> Unit) {
        resolving = true
        error = null
        try {
            val trackId = resolveTrackId(raw)
            if (trackId == null) {
                error = if (com.nakarat.beta.qr.QrTrackParser.isShortLink(raw)) {
                    ScanError.SHORT_URL_FAILED
                } else {
                    ScanError.UNREADABLE
                }
                debouncer.release()
                return
            }

            lastTrackId = trackId
            player = HiddenPlaybackSnapshot(
                isPlaying = true,
                progressMs = 0,
                durationMs = if (demoMode) HiddenPlayerLogic.DEMO_DURATION_MS else 0,
            )
            screen = ScanScreen.PLAYER
            onPlayerOpened()

            if (demoMode) {
                return
            }

            playInFlight = true
            try {
                remote.play(trackId)
                player = player.copy(isPlaying = true)
            } catch (failure: Exception) {
                if (remote.confirmRequestedTrackPlaying(trackId)) {
                    player = if (remote.snapshot.value.isPlaying) {
                        remote.snapshot.value
                    } else {
                        player.copy(isPlaying = true)
                    }
                    error = null
                    return
                }
                player = player.copy(isPlaying = false)
                error = map(failure)
            } finally {
                playInFlight = false
            }
        } finally {
            resolving = false
        }
    }

    private fun map(error: Exception): ScanError {
        val remoteError = (error as? SpotifyRemoteException)?.reason
        return when (remoteError) {
            SpotifyRemoteError.NOT_INSTALLED -> ScanError.SPOTIFY_MISSING
            SpotifyRemoteError.AUTH_FAILED -> ScanError.SPOTIFY_AUTH
            SpotifyRemoteError.NOT_CONNECTED -> ScanError.NO_DEVICE
            SpotifyRemoteError.PREMIUM_REQUIRED -> ScanError.SPOTIFY_PREMIUM
            SpotifyRemoteError.PLAY_FAILED, SpotifyRemoteError.CANCELLED, null -> ScanError.PLAYBACK_FAILED
        }
    }
}
