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
    var playCallbackHangs = false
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
    var dropPlayCalls = false
    var playStartDelayMs = 0L
    var statePublishDelayMs = 0L
    var duplicatePlayerState = false
    var suppressPlayerState = false
    var forcedObservation: PlaybackObservation? = null
    var reportedURIOverride: String? = null
    var emitPreviousTrackFirst = false
    var pausedAfterPlayMs = 0L
    var durationDelayMs = 0L
    var hideDuration = false
    /** Successful connects that look connected but never deliver player state, and whose play/resume calls fail. */
    var deadConnectionsRemaining = 0
    var connectionIsDead = false
        private set
    var disconnectCount = 0
        private set
    private var previousURI: String? = null
    private var playStartedAt = 0L
    var subscribeCount = 0
        private set
    var pauseCount = 0
        private set
    var resumeCount = 0
        private set
    private var subscribed = false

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
        subscribed = false
        if (deadConnectionsRemaining > 0) {
            deadConnectionsRemaining -= 1
            connectionIsDead = true
        } else {
            connectionIsDead = false
        }
        onConnected?.invoke()
        if (!connectionIsDead) {
            publishState()
        }
    }

    override fun disconnect() {
        disconnectCount += 1
        positionAnchorMs = currentPosition()
        isConnected = false
        subscribed = false
        connectionIsDead = false
        onDisconnected?.invoke()
    }

    fun markConnectionDead() {
        connectionIsDead = true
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
        if (!withholdsPlayerState()) {
            publishState()
        }
        return true
    }

    override suspend fun play(uri: String): Exception? {
        playURIs.add(uri)
        if (connectionIsDead) {
            return Exception("The request failed.")
        }
        if (playStartDelayMs > 0) {
            kotlinx.coroutines.delay(playStartDelayMs)
        }
        previousURI = currentURI
        if (dropPlayCalls) return null
        startTrack(uri)
        if (emitPreviousTrackFirst) {
            previousURI?.let { previous ->
                onPlayerState?.invoke(
                    PlaybackObservation(previous, isPaused = false, positionMs = 12_000, durationMs = durationMs),
                )
            }
        }
        if (pausedAfterPlayMs > 0) {
            isPaused = true
            publishState()
            kotlinx.coroutines.delay(pausedAfterPlayMs)
            isPaused = false
        }
        publishState()
        if (playCallbackHangs) {
            kotlinx.coroutines.delay(30_000)
        }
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
        pauseCount += 1
        positionAnchorMs = currentPosition()
        isPaused = true
        publishState()
    }

    override suspend fun resume() {
        resumeCount += 1
        if (connectionIsDead) {
            throw Exception("The request failed.")
        }
        positionAnchorAt = System.currentTimeMillis()
        isPaused = false
        publishState()
    }

    override suspend fun seekToStart() {
        if (connectionIsDead) {
            throw Exception("The request failed.")
        }
        positionAnchorMs = 0
        positionAnchorAt = System.currentTimeMillis()
        isPaused = false
        publishState()
    }

    override suspend fun fetchPlayerState(): PlaybackObservation? = observation()

    fun currentPositionMs(): Int = currentPosition()

    fun jumpPlayback(toMs: Int) {
        positionAnchorMs = toMs.coerceAtLeast(0)
        positionAnchorAt = System.currentTimeMillis()
        publishState()
    }

    override fun subscribeToPlayerState() {
        if (subscribed) return
        subscribed = true
        subscribeCount += 1
        if (!connectionIsDead) {
            publishState()
        }
    }

    fun emit(observation: PlaybackObservation) {
        deliver(observation)
    }

    override fun accessToken(fromUri: String): String? {
        val marker = "access_token="
        val index = fromUri.indexOf(marker)
        if (index < 0) return null
        return fromUri.substring(index + marker.length).substringBefore('&').ifBlank { null }
    }

    override fun authorizationFailed(fromUri: String): Boolean = fromUri.contains("error=")

    private fun withholdsPlayerState(): Boolean =
        connectionIsDead || (deadConnectionsRemaining > 0 && !isConnected)

    fun observation(): PlaybackObservation? {
        if (withholdsPlayerState()) return null
        forcedObservation?.let { return it }
        if (suppressPlayerState) return null
        // Relink override applies only after this fake has started a track.
        val playingURI = currentURI ?: return null
        val uri = reportedURIOverride ?: playingURI
        val durationReady = !hideDuration &&
            (durationDelayMs == 0L || System.currentTimeMillis() - playStartedAt >= durationDelayMs)
        return PlaybackObservation(
            trackURI = uri,
            isPaused = isPaused,
            positionMs = currentPosition(),
            durationMs = if (durationReady) durationMs else 0,
        )
    }

    fun publishCurrentState() {
        publishState()
    }

    fun finishTrack() {
        positionAnchorMs = durationMs
        isPaused = true
        publishState()
    }

    private fun startTrack(uri: String) {
        positionAnchorMs = 0
        playStartedAt = System.currentTimeMillis()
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
        if (withholdsPlayerState()) return
        observation()?.let { deliver(it) }
    }

    private fun deliver(observation: PlaybackObservation) {
        val copies = if (duplicatePlayerState) 2 else 1
        if (statePublishDelayMs <= 0L) {
            repeat(copies) { onPlayerState?.invoke(observation) }
            return
        }
        // Tests that need delayed delivery call emit after waiting; this flag only marks the mode.
        repeat(copies) { onPlayerState?.invoke(observation) }
    }
}
