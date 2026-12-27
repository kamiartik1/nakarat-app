package com.nakarat.beta.spotify

import com.nakarat.beta.player.ColdStartPlaybackMachine
import com.nakarat.beta.player.HiddenPlaybackSnapshot
import com.nakarat.beta.player.HiddenPlayerLogic
import com.nakarat.beta.player.PlaybackConfirmation
import com.nakarat.beta.player.PlaybackEvent
import com.nakarat.beta.player.PlaybackObservation
import com.nakarat.beta.player.PlaybackPhase
import com.nakarat.beta.player.PlaybackReconciler
import com.nakarat.beta.player.PlaybackTiming
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Controls Spotify through App Remote.
 * Playback stays in Spotify; this object never surfaces track metadata to the UI.
 */
class SpotifyRemote(
    private val transport: SpotifyTransport,
    private val timing: PlaybackTiming = PlaybackTiming.production,
    accessToken: String? = null,
    private val persistToken: (String?) -> Unit = {},
) {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _isAuthorized = MutableStateFlow(false)
    val isAuthorized: StateFlow<Boolean> = _isAuthorized.asStateFlow()

    private val _snapshot = MutableStateFlow(HiddenPlaybackSnapshot.idle)
    val snapshot: StateFlow<HiddenPlaybackSnapshot> = _snapshot.asStateFlow()

    private val _phase = MutableStateFlow(PlaybackPhase.IDLE)
    val phase: StateFlow<PlaybackPhase> = _phase.asStateFlow()

    private val connectMutex = Mutex()
    private val connectWaiters = mutableListOf<CompletableDeferred<Boolean>>()
    private var pendingTrackURI: String? = null
    private var requestedTrackURI: String? = null
    private var lastObservation: PlaybackObservation? = null
    private var authorizeInFlight = false
    private var playInFlight = false
    private var connectRetries = 0
    private var storedToken: String? = accessToken?.takeIf { it.isNotBlank() }

    init {
        transport.onConnected = { handleConnected() }
        transport.onConnectFailed = { handleConnectFailed() }
        transport.onDisconnected = { _isConnected.value = false }
        transport.onPlayerState = { apply(it) }
        if (!storedToken.isNullOrBlank()) {
            transport.accessToken = storedToken
            _isAuthorized.value = true
        }
    }

    val hasAccessToken: Boolean
        get() = !(transport.accessToken.isNullOrBlank()) || !storedToken.isNullOrBlank()

    val isPlayingRequestedTrack: Boolean
        get() {
            val requested = requestedTrackURI ?: return false
            return PlaybackReconciler.confirm(requested, lastObservation) ==
                PlaybackConfirmation.REQUESTED_TRACK_PLAYING
        }

    suspend fun confirmRequestedTrackPlaying(trackId: String): Boolean {
        val uri = "spotify:track:$trackId"
        requestedTrackURI = uri
        if (isPlayingRequestedTrack) return true
        connectAndWait(timing.connectRetryMs)
        transport.subscribeToPlayerState()
        return waitForRequestedTrack(uri, timing.confirmMs)
    }

    fun handleOpenURI(uri: String?) {
        if (uri.isNullOrBlank()) return
        val token = transport.accessToken(uri)
        if (!token.isNullOrBlank()) {
            applyToken(token)
            connectIfPossible()
            return
        }
        if (transport.authorizationFailed(uri)) {
            authorizeInFlight = false
            advance(PlaybackEvent.WakeRejected)
        }
    }

    fun applyToken(token: String) {
        storedToken = token
        transport.accessToken = token
        persistToken(token)
        _isAuthorized.value = true
    }

    fun markAuthorized() {
        _isAuthorized.value = true
        if (storedToken.isNullOrBlank()) {
            storedToken = "authorized"
            persistToken(storedToken)
        }
    }

    fun disconnectUser() {
        pendingTrackURI = null
        authorizeInFlight = false
        if (transport.isConnected) {
            transport.disconnect()
        }
        transport.accessToken = null
        storedToken = null
        persistToken(null)
        _isAuthorized.value = false
        _isConnected.value = false
        _snapshot.value = HiddenPlaybackSnapshot.idle
        _phase.value = PlaybackPhase.IDLE
    }

    fun appBecameActive() {
        connectIfPossible()
        if (!(authorizeInFlight || _phase.value == PlaybackPhase.WAITING_FOR_SPOTIFY_RETURN ||
                _phase.value == PlaybackPhase.RECONNECTING)
        ) {
            return
        }
        advance(PlaybackEvent.SpotifyReturned)
    }

    fun appWentBackground() {
        if (authorizeInFlight || playInFlight) return
        if (transport.isConnected) {
            transport.disconnect()
        }
        _isConnected.value = false
    }

    suspend fun play(trackId: String) {
        val uri = "spotify:track:$trackId"
        pendingTrackURI = uri
        requestedTrackURI = uri
        _phase.value = PlaybackPhase.IDLE
        playInFlight = true
        try {
            advance(PlaybackEvent.Scan(connected = transport.isConnected, hasToken = hasAccessToken))
            try {
                when {
                    transport.isConnected -> playAndConfirm(uri)
                    hasAccessToken && connectAndWait(timing.connectProbeMs) -> {
                        advance(PlaybackEvent.ConnectSucceeded)
                        playAndConfirm(uri)
                    }
                    else -> {
                        if (hasAccessToken) {
                            advance(PlaybackEvent.ConnectFailed)
                        }
                        wakeAndConfirm(uri)
                    }
                }
                advance(PlaybackEvent.RequestedTrackPlaying)
                _snapshot.value = _snapshot.value.copy(isPlaying = true)
                refreshSnapshot()
            } catch (error: Exception) {
                if (waitForRequestedTrack(uri, timing.confirmMs)) {
                    advance(PlaybackEvent.RequestedTrackPlaying)
                    _snapshot.value = _snapshot.value.copy(isPlaying = true)
                    return
                }
                if (_phase.value != PlaybackPhase.FAILED) {
                    advance(PlaybackEvent.RetriesExhausted)
                }
                throw error
            }
        } finally {
            playInFlight = false
            pendingTrackURI = null
        }
    }

    suspend fun pause() {
        if (!transport.isConnected) return
        transport.pause()
        _snapshot.value = _snapshot.value.copy(isPlaying = false)
    }

    suspend fun resume() {
        if (!transport.isConnected) {
            val connected = connectAndWait(timing.connectRetryMs)
            if (!connected) {
                val uri = requestedTrackURI
                if (uri != null) {
                    wakeAndConfirm(uri)
                    return
                }
                throw SpotifyRemoteException(SpotifyRemoteError.NOT_CONNECTED)
            }
        }
        transport.resume()
        _snapshot.value = _snapshot.value.copy(isPlaying = true)
    }

    suspend fun restart() {
        if (!transport.isConnected) {
            val connected = connectAndWait(timing.connectRetryMs)
            if (!connected) {
                throw SpotifyRemoteException(SpotifyRemoteError.NOT_CONNECTED)
            }
        }
        transport.seekToStart()
        if (!_snapshot.value.isPlaying) {
            resume()
        }
        _snapshot.value = _snapshot.value.copy(progressMs = 0, isPlaying = true)
    }

    suspend fun refreshSnapshot() {
        if (!transport.isConnected) return
        transport.fetchPlayerState()?.let { apply(it) }
    }

    fun connectIfPossible() {
        if (!hasAccessToken || transport.isConnected) return
        if (transport.accessToken.isNullOrBlank()) {
            transport.accessToken = storedToken
        }
        transport.connect()
    }

    private suspend fun playAndConfirm(uri: String) {
        _phase.value = PlaybackPhase.ISSUING_PLAY
        transport.subscribeToPlayerState()
        if (waitForRequestedTrack(uri, minOf(600L, timing.confirmMs))) {
            return
        }

        var lastCallbackFailed = false
        for (attempt in 1..PlaybackReconciler.MAX_ATTEMPTS) {
            _phase.value = PlaybackPhase.ISSUING_PLAY
            val error = transport.play(uri)
            lastCallbackFailed = error != null
            if (lastCallbackFailed) {
                advance(PlaybackEvent.PlayCallbackFailed)
            }
            _phase.value = PlaybackPhase.CONFIRMING_PLAYBACK
            val confirmed = waitForRequestedTrack(uri, timing.confirmMs)
            val decision = PlaybackReconciler.decide(
                confirmation = PlaybackReconciler.confirm(uri, lastObservation),
                callbackFailed = lastCallbackFailed,
                attempt = attempt,
            )
            if (confirmed || decision == PlaybackAttemptDecisionSuccess) {
                return
            }
            if (decision == com.nakarat.beta.player.PlaybackAttemptDecision.FAILED) break

            if (transport.isConnected) {
                transport.disconnect()
            }
            _isConnected.value = false
            if (connectAndWait(timing.connectRetryMs)) {
                transport.subscribeToPlayerState()
                continue
            }
            wakeAndConfirm(uri)
            return
        }

        if (waitForRequestedTrack(uri, timing.confirmMs)) {
            return
        }
        throw SpotifyRemoteException(
            if (lastCallbackFailed) SpotifyRemoteError.PLAY_FAILED else SpotifyRemoteError.NOT_CONNECTED,
        )
    }

    /**
     * Cold path. App Remote cannot wake a killed Spotify, so this always passes the scanned URI.
     */
    private suspend fun wakeAndConfirm(uri: String) {
        _phase.value = PlaybackPhase.WAKING_SPOTIFY
        authorizeInFlight = true
        try {
            val installed = transport.authorizeAndPlayURI(uri)
            if (!installed) {
                advance(PlaybackEvent.WakeRejected)
                throw SpotifyRemoteException(SpotifyRemoteError.NOT_INSTALLED)
            }
            advance(PlaybackEvent.WakeAccepted)

            val deadline = System.currentTimeMillis() + timing.wakeReturnMs
            while (System.currentTimeMillis() < deadline) {
                if (_phase.value == PlaybackPhase.FAILED) {
                    throw SpotifyRemoteException(SpotifyRemoteError.AUTH_FAILED)
                }
                _phase.value = PlaybackPhase.RECONNECTING
                if (connectAndWait(timing.connectRetryMs, showAuthView = true)) {
                    advance(PlaybackEvent.ConnectSucceeded)
                    transport.subscribeToPlayerState()
                    _phase.value = PlaybackPhase.CONFIRMING_PLAYBACK
                    if (waitForRequestedTrack(uri, timing.confirmMs)) {
                        return
                    }
                    advance(PlaybackEvent.RequestedTrackNotReady)
                    val error = transport.play(uri)
                    if (waitForRequestedTrack(uri, timing.confirmMs)) {
                        return
                    }
                    if (error == null && lastObservation == null) {
                        return
                    }
                }
                delay(timing.pollMs)
            }

            if (waitForRequestedTrack(uri, timing.confirmMs)) {
                return
            }
            advance(PlaybackEvent.RetriesExhausted)
            throw SpotifyRemoteException(SpotifyRemoteError.NOT_CONNECTED)
        } finally {
            authorizeInFlight = false
        }
    }

    private suspend fun connectAndWait(timeoutMs: Long, showAuthView: Boolean = false): Boolean {
        if (transport.isConnected) return true
        if (!hasAccessToken && !showAuthView) return false
        val waiter = CompletableDeferred<Boolean>()
        connectMutex.withLock { connectWaiters.add(waiter) }
        connectIfPossible(showAuthView)
        if (transport.isConnected) {
            connectMutex.withLock { connectWaiters.remove(waiter) }
            return true
        }
        val result = withTimeoutOrNull(timeoutMs) { waiter.await() }
        connectMutex.withLock { connectWaiters.remove(waiter) }
        return result ?: transport.isConnected
    }

    private fun connectIfPossible(showAuthView: Boolean) {
        if (transport.isConnected) return
        if (transport.accessToken.isNullOrBlank()) {
            transport.accessToken = storedToken
        }
        transport.connect(showAuthView)
    }

    private suspend fun waitForRequestedTrack(uri: String, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (PlaybackReconciler.confirm(uri, lastObservation) ==
                PlaybackConfirmation.REQUESTED_TRACK_PLAYING
            ) {
                return true
            }
            transport.fetchPlayerState()?.let { observation ->
                apply(observation)
                if (PlaybackReconciler.confirm(uri, lastObservation) ==
                    PlaybackConfirmation.REQUESTED_TRACK_PLAYING
                ) {
                    return true
                }
            }
            delay(timing.pollMs)
        }
        return PlaybackReconciler.confirm(uri, lastObservation) ==
            PlaybackConfirmation.REQUESTED_TRACK_PLAYING
    }

    private fun handleConnected() {
        _isConnected.value = true
        connectRetries = 0
        transport.subscribeToPlayerState()
        flushConnectWaiters(success = true)
        lastObservation?.let { apply(it) }
        if (authorizeInFlight) {
            advance(PlaybackEvent.ConnectSucceeded)
        }
    }

    private fun handleConnectFailed() {
        _isConnected.value = false
        if (hasAccessToken && connectRetries < 2 && connectWaiters.isNotEmpty() && !authorizeInFlight) {
            connectRetries += 1
            transport.connect()
        }
    }

    private fun flushConnectWaiters(success: Boolean) {
        val waiters = connectWaiters.toList()
        connectWaiters.clear()
        waiters.forEach { waiter ->
            if (!waiter.isCompleted) waiter.complete(success)
        }
    }

    private fun apply(observation: PlaybackObservation) {
        lastObservation = observation
        _snapshot.value = HiddenPlayerLogic.snapshot(
            isPaused = observation.isPaused,
            positionMs = observation.positionMs,
            durationMs = observation.durationMs,
        )
    }

    private fun advance(event: PlaybackEvent) {
        _phase.value = ColdStartPlaybackMachine.reduce(_phase.value, event)
    }

    companion object {
        private val PlaybackAttemptDecisionSuccess =
            com.nakarat.beta.player.PlaybackAttemptDecision.SUCCEEDED
    }
}
