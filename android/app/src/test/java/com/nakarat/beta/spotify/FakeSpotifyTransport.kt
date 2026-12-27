package com.nakarat.beta.spotify

import com.nakarat.beta.player.PlaybackObservation

/** In-memory Spotify used by the scan-to-play simulation tests. */
class FakeSpotifyTransport : SpotifyTransport {
    override var isConnected: Boolean = false
    override var accessToken: String? = null

    override var onConnected: (() -> Unit)? = null
    override var onConnectFailed: (() -> Unit)? = null
    override var onDisconnected: (() -> Unit)? = null
    override var onPlayerState: ((PlaybackObservation) -> Unit)? = null

    /** Killed Spotify cannot accept App Remote connections until it is woken. */
    var isKilled = false
    var isInstalled = true
    var connectFailuresRemaining = 0
    var playCallbackFails = false
    var wakeStartsRequestedTrack = true

    val authorizeURIs = mutableListOf<String>()
    val playURIs = mutableListOf<String>()
    var connectCount = 0
        private set
    var currentURI: String? = null
        private set
    var isPaused = true
        private set
    var durationMs = 216_000
    var lateFailureAfterConfirm = false

    private var positionAnchorMs = 0
    private var positionAnchorAt = 0L

    override fun connect() = connect(showAuthView = false)

    override fun connect(showAuthView: Boolean) {
        connectCount += 1
        if (isKilled) {
            isConnected = false
            onConnectFailed?.invoke()
            return
        }
        if (connectFailuresRemaining > 0) {
            connectFailuresRemaining -= 1
            isConnected = false
            onConnectFailed?.invoke()
            return
        }
        isConnected = true
        onConnected?.invoke()
        publishState()
    }

    override fun disconnect() {
        isConnected = false
        onDisconnected?.invoke()
    }

    override suspend fun authorizeAndPlayURI(uri: String): Boolean {
        authorizeURIs.add(uri)
        if (!isInstalled) return false
        isKilled = false
        if (accessToken == null) {
            accessToken = "fake-token"
        }
        if (wakeStartsRequestedTrack) {
            startTrack(uri)
        }
        publishState()
        return true
    }

    override suspend fun play(uri: String): Exception? {
        playURIs.add(uri)
        startTrack(uri)
        publishState()
        if (lateFailureAfterConfirm) {
            kotlinx.coroutines.delay(40)
            return Exception("late wake timeout")
        }
        return if (playCallbackFails) {
            Exception("End of stream.")
        } else {
            null
        }
    }

    override suspend fun pause() {
        positionAnchorMs = currentPosition()
        isPaused = true
        publishState()
    }

    override suspend fun resume() {
        positionAnchorAt = System.currentTimeMillis()
        isPaused = false
        publishState()
    }

    override suspend fun seekToStart() = Unit

    override suspend fun fetchPlayerState(): PlaybackObservation? = observation()

    override fun subscribeToPlayerState() {
        publishState()
    }

    override fun accessToken(fromUri: String): String? {
        val marker = "access_token="
        val index = fromUri.indexOf(marker)
        if (index < 0) return null
        return fromUri.substring(index + marker.length).substringBefore('&').ifBlank { null }
    }

    override fun authorizationFailed(fromUri: String): Boolean = fromUri.contains("error=")

    fun observation(): PlaybackObservation? {
        val uri = currentURI ?: return null
        return PlaybackObservation(
            trackURI = uri,
            isPaused = isPaused,
            positionMs = currentPosition(),
            durationMs = durationMs,
        )
    }

    fun publishCurrentState() {
        publishState()
    }

    private fun startTrack(uri: String) {
        if (currentURI != uri) {
            positionAnchorMs = 0
        } else if (isPaused) {
            positionAnchorMs = currentPosition()
        }
        currentURI = uri
        isPaused = false
        positionAnchorAt = System.currentTimeMillis()
    }

    private fun currentPosition(): Int {
        if (isPaused) return positionAnchorMs.coerceAtLeast(0)
        val elapsed = (System.currentTimeMillis() - positionAnchorAt).toInt().coerceAtLeast(0)
        return (positionAnchorMs + elapsed).coerceAtMost(durationMs)
    }

    private fun publishState() {
        observation()?.let { onPlayerState?.invoke(it) }
    }
}
