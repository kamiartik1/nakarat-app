package com.nakarat.beta.spotify

import com.nakarat.beta.player.ColdStartPlaybackMachine
import com.nakarat.beta.player.HiddenPlaybackSnapshot
import com.nakarat.beta.player.HiddenPlayerLogic
import com.nakarat.beta.player.LivePlaybackReading
import com.nakarat.beta.player.PlaybackConfirmation
import com.nakarat.beta.player.PlaybackEvent
import com.nakarat.beta.player.PlaybackObservation
import com.nakarat.beta.player.PlaybackPhase
import com.nakarat.beta.player.PlaybackProgressClock
import com.nakarat.beta.player.PlaybackReconciler
import com.nakarat.beta.player.PlaybackTiming
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.supervisorScope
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
    private var rulesBrowseActive = false
    private var connectRetries = 0
    private var storedToken: String? = accessToken?.takeIf { it.isNotBlank() }
    private var playGeneration = 0
    private var confirmedGeneration = 0
    private var commandSerial = 0
    private var expectPaused = false
    private var commandSettled = true
    var playbackSerial = 0
        private set
    private var trackURIBeforePlay: String? = null
    private var sawPlayingState = false
    private var acceptedRelinkURI: String? = null
    private var settleUntilMs = 0L
    private var subscribed = false
    private val progressClock = PlaybackProgressClock()

    init {
        transport.onConnected = {
            PlaybackDiagnostics.record("connect")
            handleConnected()
        }
        transport.onConnectFailed = {
            val detail = (transport as? SpotifyAppRemoteTransport)?.lastConnectError
            if (detail.isNullOrBlank()) {
                PlaybackDiagnostics.record("connect failed")
            }
            handleConnectFailed()
        }
        transport.onDisconnected = {
            PlaybackDiagnostics.record("disconnect")
            _isConnected.value = false
            subscribed = false
        }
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
            return PlaybackReconciler.playbackStarted(
                requested,
                lastObservation,
                trackURIBeforePlay,
                acceptedRelinkURI,
            )
        }

    val isPlaybackConfirmed: Boolean
        get() = isPlayingRequestedTrack || sawPlayingState

    val hasConfirmedPlayback: Boolean
        get() = confirmedGeneration == playGeneration && playGeneration != 0 && isPlaybackConfirmed

    suspend fun confirmRequestedTrackPlaying(trackId: String): Boolean {
        val uri = "spotify:track:$trackId"
        requestedTrackURI = uri
        if (isPlayingRequestedTrack) return true
        connectAndWait(timing.connectRetryMs)
        subscribeOnce()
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
        cancelPlayWork()
        progressClock.reset()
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
        if (transport.isConnected) {
            subscribeOnce()
        } else {
            connectIfPossible()
        }
        tickProgress()
        if (!(authorizeInFlight || _phase.value == PlaybackPhase.WAITING_FOR_SPOTIFY_RETURN ||
                _phase.value == PlaybackPhase.RECONNECTING)
        ) {
            return
        }
        advance(PlaybackEvent.SpotifyReturned)
    }

    fun holdConnectionForRules(hold: Boolean) {
        rulesBrowseActive = hold
    }

    fun appWentBackground() {
        if (authorizeInFlight || playInFlight || rulesBrowseActive) return
        if (transport.isConnected) {
            transport.disconnect()
        }
        _isConnected.value = false
    }

    suspend fun play(trackId: String) {
        val uri = "spotify:track:$trackId"
        val generation = ++playGeneration
        playbackSerial += 1
        commandSerial += 1
        expectPaused = false
        commandSettled = false
        pendingTrackURI = uri
        requestedTrackURI = uri
        _phase.value = PlaybackPhase.IDLE
        playInFlight = true
        lastObservation = null
        sawPlayingState = false
        acceptedRelinkURI = null
        settleUntilMs = System.currentTimeMillis() + timing.settleMs
        trackURIBeforePlay = transport.fetchPlayerState()?.trackURI
        PlaybackDiagnostics.record("play requested $uri")
        try {
            advance(PlaybackEvent.Scan(connected = transport.isConnected, hasToken = hasAccessToken))
            try {
                when {
                    transport.isConnected && restartIfSameTrack(uri) -> Unit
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
                if (generation != playGeneration) return
                val matched = waitForRequestedTrack(uri, timing.confirmMs)
                if (!matched && !isPlayingRequestedTrack) {
                    throw SpotifyRemoteException(SpotifyRemoteError.PLAY_FAILED)
                }
                markConfirmed(generation)
                refreshSnapshot()
                pollDurationIfNeeded()
            } catch (error: Exception) {
                if (generation != playGeneration) return
                if (isPlaybackConfirmed || waitForRequestedTrack(uri, timing.failureWindowMs)) {
                    markConfirmed(generation)
                    return
                }
                if (hasConfirmedPlayback) return
                PlaybackDiagnostics.record("play failed ${error.message}")
                if (_phase.value != PlaybackPhase.FAILED) {
                    advance(PlaybackEvent.RetriesExhausted)
                }
                refreshSnapshot()
                throw error
            }
        } finally {
            if (generation == playGeneration) {
                playInFlight = false
                pendingTrackURI = null
            }
        }
    }

    fun cancelPlayWork() {
        playGeneration += 1
        playInFlight = false
        authorizeInFlight = false
    }

    /**
     * A late wake timeout, retry, or play callback must not surface after the
     * requested track is already confirmed playing.
     */
    fun applyLatePlaybackFailure(): Boolean {
        if (isPlayingRequestedTrack || hasConfirmedPlayback || _phase.value == PlaybackPhase.PLAYING) {
            markConfirmed(playGeneration)
            return false
        }
        return true
    }

    suspend fun pause() {
        pause(playbackSerial)
    }

    /** A pause started while leaving the player must not stop a song a newer scan already started. */
    suspend fun pause(serial: Int) {
        if (serial != playbackSerial) return
        commandSerial += 1
        val serialNow = commandSerial
        expectPaused = true
        commandSettled = false
        progressClock.resync(
            positionMs = _snapshot.value.progressMs,
            durationMs = _snapshot.value.durationMs,
            playing = false,
        )
        tickProgress()
        if (!transport.isConnected) {
            connectAndWait(timing.connectRetryMs)
        }
        if (serial != playbackSerial || !transport.isConnected) return
        PlaybackDiagnostics.record("pause sent by user")
        transport.pause()
        if (serial != playbackSerial || serialNow != commandSerial) return
        transport.fetchPlayerState()?.let { apply(it, serialNow) }
        if (serial == playbackSerial && serialNow == commandSerial) {
            progressClock.resync(
                positionMs = _snapshot.value.progressMs,
                durationMs = _snapshot.value.durationMs,
                playing = false,
            )
            tickProgress()
        }
    }

    suspend fun resume() {
        commandSerial += 1
        val serialNow = commandSerial
        expectPaused = false
        commandSettled = false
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
        PlaybackDiagnostics.record("resume sent by user")
        try {
            transport.resume()
        } catch (error: Exception) {
            PlaybackDiagnostics.record("resume error ${error.message}")
            if (serialNow != commandSerial) return
            // A cold-wake socket can report connected while player API calls fail immediately.
            dropConnection()
            val connected = connectAndWait(timing.connectRetryMs)
            if (!connected) throw error
            subscribeOnce()
            transport.fetchPlayerState()?.let { observation ->
                apply(observation, serialNow)
                val requested = requestedTrackURI
                if (!observation.isPaused && requested != null &&
                    PlaybackReconciler.sameTrack(observation.trackURI, requested)
                ) {
                    if (serialNow == commandSerial) {
                        progressClock.resync(
                            positionMs = _snapshot.value.progressMs,
                            durationMs = _snapshot.value.durationMs,
                            playing = true,
                        )
                        tickProgress()
                    }
                    return
                }
            }
            transport.resume()
        }
        if (serialNow != commandSerial) return
        transport.fetchPlayerState()?.let { apply(it, serialNow) }
        if (serialNow == commandSerial) {
            progressClock.resync(
                positionMs = _snapshot.value.progressMs,
                durationMs = _snapshot.value.durationMs,
                playing = true,
            )
            tickProgress()
        }
    }

    suspend fun restart() {
        if (!transport.isConnected) {
            val connected = connectAndWait(timing.connectRetryMs)
            if (!connected) {
                throw SpotifyRemoteException(SpotifyRemoteError.NOT_CONNECTED)
            }
        }
        try {
            transport.seekToStart()
        } catch (error: Exception) {
            PlaybackDiagnostics.record("restart error ${error.message}")
            dropConnection()
            val connected = connectAndWait(timing.connectRetryMs)
            if (!connected) throw error
            subscribeOnce()
            transport.seekToStart()
        }
        if (!_snapshot.value.isPlaying) {
            resume()
        }
        progressClock.resync(positionMs = 0, durationMs = _snapshot.value.durationMs, playing = true)
        tickProgress()
    }

    /// Read the current Spotify player state without playing, pausing, or seeking.
    /// Reconnects App Remote if the app backgrounded, but does not wake a killed Spotify.
    suspend fun readLivePlayback(): LivePlaybackReading {
        if (!transport.isConnected) {
            connectAndWait(timing.connectRetryMs)
        }
        if (!transport.isConnected) return LivePlaybackReading.disconnected
        subscribeOnce()
        val observation = transport.fetchPlayerState()
            ?: return LivePlaybackReading(
                connected = true,
                trackURI = "",
                isPaused = true,
                positionMs = 0,
                durationMs = 0,
            )
        apply(observation)
        tickProgress()
        return LivePlaybackReading(
            connected = true,
            trackURI = observation.trackURI,
            isPaused = observation.isPaused,
            positionMs = observation.positionMs,
            durationMs = observation.durationMs,
        )
    }

    private suspend fun restartIfSameTrack(uri: String): Boolean {
        val current = transport.fetchPlayerState() ?: return false
        if (!PlaybackReconciler.sameTrack(current.trackURI, uri)) return false
        PlaybackDiagnostics.record("scan same track restart requested=$uri reported=${current.trackURI} pos=${current.positionMs}")
        return try {
            transport.seekToStart()
            if (current.isPaused) transport.resume()
            waitUntil(timing.confirmMs) {
                val state = transport.fetchPlayerState() ?: return@waitUntil false
                apply(state)
                PlaybackReconciler.sameTrack(state.trackURI, uri) && !state.isPaused && state.positionMs < 2_500
            }
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun pollDurationIfNeeded() {
        if (_snapshot.value.durationMs > 0) return
        val deadline = System.currentTimeMillis() + 1_000L
        while (System.currentTimeMillis() < deadline && _snapshot.value.durationMs == 0) {
            transport.fetchPlayerState()?.let { apply(it) }
            if (_snapshot.value.durationMs > 0) return
            delay(timing.pollMs)
        }
    }

    private suspend fun waitUntil(timeoutMs: Long, condition: suspend () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            delay(timing.pollMs)
        }
        return condition()
    }

    suspend fun refreshSnapshot() {
        if (!transport.isConnected) return
        subscribeOnce()
        val serial = commandSerial
        transport.fetchPlayerState()?.let { apply(it, serial) }
        tickProgress()
    }

    private fun subscribeOnce() {
        if (!transport.isConnected || subscribed) return
        subscribed = true
        transport.subscribeToPlayerState()
    }

    fun tickProgress() {
        if (progressClock.snapshot().durationMs == 0 && lastObservation == null) return
        _snapshot.value = progressClock.snapshot()
        if (isPlayingRequestedTrack && !expectPaused) {
            markConfirmed(playGeneration)
        }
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
        subscribeOnce()

        var lastCallbackFailed = false
        for (attempt in 1..PlaybackReconciler.MAX_ATTEMPTS) {
            _phase.value = PlaybackPhase.ISSUING_PLAY
            // Every scan issues play for the newly scanned URI, even if another song is already active.
            PlaybackDiagnostics.record("playUri sent $uri")
            val error = playUntilConfirmedOrCallback(uri)
            lastCallbackFailed = error != null
            PlaybackDiagnostics.record(
                if (error == null) "playUri callback ok" else "playUri callback error ${error.message}",
            )
            if (lastCallbackFailed) {
                advance(PlaybackEvent.PlayCallbackFailed)
            }
            _phase.value = PlaybackPhase.CONFIRMING_PLAYBACK
            // A silent socket never delivers player state. Do not spend the full failure window on it.
            val silent = lastCallbackFailed && lastObservation == null
            val window = when {
                silent -> timing.confirmMs
                lastCallbackFailed -> timing.failureWindowMs
                else -> timing.confirmMs
            }
            val confirmed = waitForRequestedTrack(uri, window)
            if (confirmed || isPlayingRequestedTrack) {
                return
            }
            if (attempt == PlaybackReconciler.MAX_ATTEMPTS) break

            if (silent) {
                PlaybackDiagnostics.record("reconnect silent connection")
            }
            dropConnection()
            if (connectAndWait(timing.connectRetryMs)) {
                subscribeOnce()
                continue
            }
            wakeAndConfirm(uri)
            return
        }

        if (waitForRequestedTrack(uri, timing.failureWindowMs) || isPlayingRequestedTrack) {
            return
        }
        throw SpotifyRemoteException(SpotifyRemoteError.PLAY_FAILED)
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
                    subscribeOnce()
                    transport.returnToForeground()
                    // Wake may already have started this track. Read player state before sending play again.
                    if (adoptWakePlaybackIfReady(uri)) {
                        return
                    }
                    if (lastObservation == null) {
                        PlaybackDiagnostics.record("reconnect silent connection")
                        dropConnection()
                        delay(timing.pollMs)
                        continue
                    }
                    _phase.value = PlaybackPhase.ISSUING_PLAY
                    PlaybackDiagnostics.record("playUri sent $uri")
                    val error = playUntilConfirmedOrCallback(uri)
                    PlaybackDiagnostics.record(
                        if (error == null) "playUri callback ok" else "playUri callback error ${error.message}",
                    )
                    val silent = error != null && lastObservation == null
                    val window = when {
                        silent -> timing.confirmMs
                        error != null -> timing.failureWindowMs
                        else -> timing.confirmMs
                    }
                    if (waitForRequestedTrack(uri, window)) {
                        return
                    }
                    if (silent || error != null) {
                        PlaybackDiagnostics.record("reconnect after play failed")
                        dropConnection()
                    }
                }
                delay(timing.pollMs)
            }

            if (waitForRequestedTrack(uri, timing.failureWindowMs) || isPlaybackConfirmed) {
                return
            }
            if (!applyLatePlaybackFailure()) {
                return
            }
            advance(PlaybackEvent.RetriesExhausted)
            throw SpotifyRemoteException(SpotifyRemoteError.NOT_CONNECTED)
        } finally {
            authorizeInFlight = false
        }
    }

    /// After wake, accept playback only when player state already shows the scanned track.
    private suspend fun adoptWakePlaybackIfReady(uri: String): Boolean {
        val deadline = System.currentTimeMillis() + timing.stateReadyMs
        while (System.currentTimeMillis() < deadline) {
            val observation = transport.fetchPlayerState()
            if (observation != null) {
                apply(observation)
                if (isPlaybackStarted(uri)) return true
                if (PlaybackReconciler.sameTrack(observation.trackURI, uri) && observation.isPaused) {
                    PlaybackDiagnostics.record("wake loaded requested track paused")
                    return try {
                        transport.resume()
                        waitForRequestedTrack(uri, timing.confirmMs)
                    } catch (error: Exception) {
                        PlaybackDiagnostics.record("wake resume error ${error.message}")
                        false
                    }
                }
                // A different URI is not this card. The caller issues play for the scanned track.
                return false
            }
            delay(timing.pollMs)
        }
        return isPlaybackStarted(uri)
    }

    private fun dropConnection() {
        if (transport.isConnected) {
            transport.disconnect()
        }
        _isConnected.value = false
        subscribed = false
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
            if (isPlaybackStarted(uri)) {
                return true
            }
            transport.fetchPlayerState()?.let { observation ->
                apply(observation)
                if (isPlaybackStarted(uri)) {
                    return true
                }
            }
            delay(timing.pollMs)
        }
        return isPlaybackStarted(uri)
    }

    private fun isPlaybackStarted(uri: String): Boolean =
        sawPlayingState || PlaybackReconciler.playbackStarted(
            uri,
            lastObservation,
            trackURIBeforePlay,
            acceptedRelinkURI,
        )

    /**
     * Start the track, but finish as soon as player state shows it playing.
     * A hung play callback is abandoned after the timeout, then player state decides.
     */
    private suspend fun playUntilConfirmedOrCallback(uri: String): Exception? = supervisorScope {
        // Capture the pre-play URI only once, before App Remote play. A later fetch can
        // already be the relinked URI and must not be treated as the previous track.
        val play = async {
            runCatching { transport.play(uri) }.getOrElse { thrown ->
                thrown as? Exception ?: Exception(thrown.message)
            }
        }
        val deadline = System.currentTimeMillis() + timing.confirmMs
        while (System.currentTimeMillis() < deadline) {
            if (isPlaybackConfirmed) break
            transport.fetchPlayerState()?.let { observation ->
                apply(observation)
            }
            if (isPlaybackConfirmed) break
            delay(timing.pollMs)
        }
        // Always let the play call finish or time out. A successful callback returns null,
        // so wrap it: withTimeoutOrNull cannot tell that apart from a timeout.
        val outcome = withTimeoutOrNull(timing.playCallbackTimeoutMs) { PlayCallback(play.await()) }
        val error = if (outcome == null) {
            Exception("Spotify play callback timed out")
        } else {
            outcome.error
        }
        if (!play.isCompleted) play.cancel()
        if (isPlaybackConfirmed) return@supervisorScope null
        error
    }

    private fun handleConnected() {
        _isConnected.value = true
        connectRetries = 0
        subscribed = false
        subscribeOnce()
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

    private fun apply(observation: PlaybackObservation, serial: Int? = null) {
        if (serial != null && serial != commandSerial) return
        PlaybackDiagnostics.record(
            "playerState requested=${requestedTrackURI ?: "-"} reported=${observation.trackURI} paused=${observation.isPaused} pos=${observation.positionMs} dur=${observation.durationMs}",
        )
        val requested = requestedTrackURI
        if (requested == null) {
            lastObservation = observation
            return
        }
        val accepted = PlaybackReconciler.isAcceptedTrack(
            requestedURI = requested,
            observation = observation,
            trackURIBeforePlay = trackURIBeforePlay,
            acceptedRelinkURI = acceptedRelinkURI,
            alreadyConfirmed = sawPlayingState,
        )
        if (!accepted) {
            if (!sawPlayingState) {
                lastObservation = observation
            }
            return
        }
        val started = PlaybackReconciler.playbackStarted(
            requested,
            observation,
            trackURIBeforePlay,
            acceptedRelinkURI,
        )
        if (started) {
            sawPlayingState = true
            commandSettled = true
            if (PlaybackReconciler.confirm(requested, observation) == PlaybackConfirmation.DIFFERENT_TRACK) {
                acceptedRelinkURI = observation.trackURI
            }
        }
        val previousPaused = lastObservation?.isPaused == true || expectPaused
        lastObservation = observation
        val duration = if (observation.durationMs > 0) {
            observation.durationMs
        } else {
            progressClock.snapshot().durationMs
        }
        val sampled = if (observation.sampledAtMs > 0L) observation else observation.copy(sampledAtMs = System.currentTimeMillis())
        val inSettle = System.currentTimeMillis() < settleUntilMs
        val playing = when {
            expectPaused -> false
            inSettle && observation.isPaused -> true
            else -> !observation.isPaused
        }
        val live = PlaybackReconciler.displayPositionMs(
            sampled.copy(durationMs = duration, isPaused = !playing),
            previousPaused = previousPaused && playing,
            nowMs = System.currentTimeMillis(),
        )
        val position = if (live > 0 || observation.durationMs > 0) {
            live
        } else {
            progressClock.snapshot().progressMs
        }
        progressClock.resync(
            positionMs = position,
            durationMs = duration,
            playing = playing,
        )
        _snapshot.value = progressClock.snapshot()
        if (started && !expectPaused) {
            markConfirmed(playGeneration)
        }
    }

    private fun markConfirmed(generation: Int) {
        if (generation != playGeneration) return
        confirmedGeneration = generation
        advance(PlaybackEvent.RequestedTrackPlaying)
        if (!expectPaused && (System.currentTimeMillis() < settleUntilMs || _snapshot.value.isPlaying || !sawPlayingState)) {
            _snapshot.value = progressClock.snapshot().copy(isPlaying = true)
        }
    }

    private fun advance(event: PlaybackEvent) {
        _phase.value = ColdStartPlaybackMachine.reduce(_phase.value, event)
    }

    private data class PlayCallback(val error: Exception?)

    companion object {
        private val PlaybackAttemptDecisionSuccess =
            com.nakarat.beta.player.PlaybackAttemptDecision.SUCCEEDED
    }
}
