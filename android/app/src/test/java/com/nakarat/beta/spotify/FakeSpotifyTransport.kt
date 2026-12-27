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
            currentURI = uri
            isPaused = false
        }
        publishState()
        return true
    }

    override suspend fun play(uri: String): Exception? {
        playURIs.add(uri)
        currentURI = uri
        isPaused = false
        publishState()
        return if (playCallbackFails) {
            Exception("End of stream.")
        } else {
            null
        }
    }

    override suspend fun pause() {
        isPaused = true
        publishState()
    }

    override suspend fun resume() {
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
            positionMs = if (isPaused) 0 else 1500,
            durationMs = 208_000,
        )
    }

    private fun publishState() {
        observation()?.let { onPlayerState?.invoke(it) }
    }
}
