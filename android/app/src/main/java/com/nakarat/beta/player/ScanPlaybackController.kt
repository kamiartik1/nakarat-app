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
    private var playGeneration = 0

    suspend fun handleScan(raw: String, onPlayerOpened: () -> Unit = {}) {
        if (screen != ScanScreen.SCANNER) return
        if (playInFlight) return
        if (!debouncer.tryAcquire(raw)) return
        resolveAndPlay(raw, onPlayerOpened)
    }

    fun leavePlayer(toScanner: Boolean) {
        playGeneration += 1
        remote.cancelPlayWork()
        player = HiddenPlaybackSnapshot.idle
        error = null
        screen = if (toScanner) ScanScreen.SCANNER else ScanScreen.SCANNER
        if (toScanner) debouncer.reset()
    }

    fun syncFromRemote() {
        player = remote.snapshot.value
        if (remote.isPlayingRequestedTrack || remote.hasConfirmedPlayback) {
            error = null
        }
    }

    fun applyLatePlaybackFailure(failure: ScanError = ScanError.PLAYBACK_FAILED) {
        syncFromRemote()
        if (remote.isPlayingRequestedTrack || remote.hasConfirmedPlayback) {
            error = null
            return
        }
        if (!remote.applyLatePlaybackFailure()) {
            error = null
            return
        }
        error = failure
        player = player.copy(isPlaying = false)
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
            com.nakarat.beta.spotify.PlaybackDiagnostics.record("scan scanned=$trackId requested=spotify:track:$trackId")
            player = if (demoMode) {
                HiddenPlaybackSnapshot(
                    isPlaying = true,
                    progressMs = 0,
                    durationMs = HiddenPlayerLogic.DEMO_DURATION_MS,
                )
            } else {
                remote.snapshot.value
            }
            screen = ScanScreen.PLAYER
            onPlayerOpened()

            if (demoMode) {
                return
            }

            val generation = ++playGeneration
            playInFlight = true
            try {
                remote.play(trackId)
                if (generation != playGeneration) return
                syncFromRemote()
                error = null
            } catch (failure: Exception) {
                if (generation != playGeneration) return
                if (remote.isPlayingRequestedTrack ||
                    remote.hasConfirmedPlayback ||
                    remote.confirmRequestedTrackPlaying(trackId)
                ) {
                    syncFromRemote()
                    error = null
                    return
                }
                applyLatePlaybackFailure(map(failure))
            } finally {
                if (generation == playGeneration) {
                    playInFlight = false
                }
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
