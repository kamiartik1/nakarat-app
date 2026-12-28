package com.nakarat.beta

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nakarat.beta.data.AppLanguage
import com.nakarat.beta.data.AppPreferences
import com.nakarat.beta.data.AppSettings
import com.nakarat.beta.data.GameMode
import com.nakarat.beta.data.ScanError
import com.nakarat.beta.player.HiddenPlayerLogic
import com.nakarat.beta.player.ScanPlaybackController
import com.nakarat.beta.player.ScanScreen
import com.nakarat.beta.qr.QrTrackParser
import com.nakarat.beta.qr.ScanDebouncer
import com.nakarat.beta.qr.ShortUrlResolver
import com.nakarat.beta.spotify.PlaybackDiagnostics
import com.nakarat.beta.spotify.SpotifyAppRemoteTransport
import com.nakarat.beta.spotify.SpotifyConfig
import com.nakarat.beta.spotify.SpotifyRemote
import com.spotify.sdk.android.auth.AuthorizationClient
import com.spotify.sdk.android.auth.AuthorizationRequest
import com.spotify.sdk.android.auth.AuthorizationResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

data class PlayerUiState(
    val isPlaying: Boolean = false,
    val progressMs: Long = 0L,
    val durationMs: Long = 0L,
    val demo: Boolean = false,
    val busy: Boolean = false,
)

data class SessionUiState(
    val resolvingScan: Boolean = false,
    val scanConfirmed: Boolean = false,
    val scanError: ScanError? = null,
    val authInProgress: Boolean = false,
    val authError: Boolean = false,
    val authFailure: com.nakarat.beta.spotify.SpotifyAuthFailure = com.nakarat.beta.spotify.SpotifyAuthFailure.GENERIC,
    val player: PlayerUiState = PlayerUiState(),
    val showNoDevice: Boolean = false,
    val authCompletedTick: Int = 0,
    val playerError: ScanError? = null,
)

class NakaratViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences(application)
    private val resolver = ShortUrlResolver()
    val scanDebouncer = ScanDebouncer()
    private val transport = SpotifyAppRemoteTransport(application)
    val spotify = SpotifyRemote(
        transport = transport,
        persistToken = { token ->
            viewModelScope.launch {
                if (token.isNullOrBlank()) prefs.disconnectSpotify()
                else prefs.saveTokens(token, "", System.currentTimeMillis() + 3_600_000L)
            }
        },
    )
    private val scanController = ScanPlaybackController(
        remote = spotify,
        debouncer = scanDebouncer,
        resolveTrackId = { raw -> resolveTrackId(raw) },
    )

    val settings: StateFlow<AppSettings> = prefs.settings.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AppSettings(),
    )

    private val _session = MutableStateFlow(SessionUiState())
    val session: StateFlow<SessionUiState> = _session.asStateFlow()

    private val _bootSettings = MutableStateFlow<AppSettings?>(null)
    val bootSettings: StateFlow<AppSettings?> = _bootSettings.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.settings.collect { loaded ->
                if (_bootSettings.value == null) {
                    _bootSettings.value = loaded
                    if (loaded.accessToken.isNotBlank()) {
                        spotify.applyToken(loaded.accessToken)
                    }
                }
            }
        }
        viewModelScope.launch {
            spotify.snapshot.collect { snapshot ->
                if (settings.value.usesDemoPlayback) return@collect
                if (scanController.screen != ScanScreen.PLAYER && _session.value.player == PlayerUiState()) {
                    return@collect
                }
                _session.update {
                    it.copy(
                        player = it.player.copy(
                            isPlaying = snapshot.isPlaying,
                            progressMs = snapshot.progressMs.toLong(),
                            durationMs = snapshot.durationMs.toLong(),
                            demo = false,
                            busy = false,
                        ),
                        playerError = if (requestedTrackConfirmedPlaying()) {
                            null
                        } else {
                            it.playerError
                        },
                    )
                }
                if (requestedTrackConfirmedPlaying()) {
                    scanController.syncFromRemote()
                    startProgressLoop()
                }
            }
        }
        NakaratApplication.foregroundListener = { foreground ->
            if (foreground) appBecameActive() else appWentBackground()
        }
        viewModelScope.launch {
            spotify.isAuthorized.collect { authorized ->
                if (authorized && !_session.value.authInProgress) {
                    // Keep settings in sync after App Remote authorization.
                }
            }
        }
    }

    var rulesBrowseActive = false
        private set
    var lastOpenedRulesURL: String? = null
        private set
    private var currentTrackId: String? = null
    private var progressJob: Job? = null
    private var previewJob: Job? = null
    private var scanJob: Job? = null
    private var playGeneration = 0
    private var lastPlayRequestTrackId: String? = null
    private var playNowInFlight = false

    fun setLanguage(language: AppLanguage) = viewModelScope.launch { prefs.setLanguage(language) }
    fun setRegion(region: String) = viewModelScope.launch { prefs.setRegion(region) }
    fun setDemoMode(enabled: Boolean) = viewModelScope.launch { prefs.setDemoMode(enabled) }
    fun setGameMode(mode: GameMode) = viewModelScope.launch { prefs.setGameMode(mode) }
    fun completeOnboarding() = viewModelScope.launch { prefs.setOnboardingComplete(true) }

    fun disconnectSpotify() = viewModelScope.launch {
        spotify.disconnectUser()
        prefs.disconnectSpotify()
        prefs.setDemoMode(false)
    }

    fun clearScanError() {
        _session.update { it.copy(scanError = null, showNoDevice = false, playerError = null) }
        scanDebouncer.release()
    }

    fun clearAuthError() {
        _session.update { it.copy(authError = false, authFailure = com.nakarat.beta.spotify.SpotifyAuthFailure.GENERIC) }
    }

    fun startSpotifyAuthorization(activity: Activity) {
        val installed = com.spotify.android.appremote.api.SpotifyAppRemote.isSpotifyInstalled(activity)
        if (!installed) {
            recordAuthFailure("spotify_not_installed", installed = false)
            return
        }
        _session.update { it.copy(authInProgress = true, authError = false) }
        val request = AuthorizationRequest.Builder(
            SpotifyConfig.CLIENT_ID,
            AuthorizationResponse.Type.TOKEN,
            SpotifyConfig.REDIRECT_URI,
        )
            .setScopes(SpotifyConfig.APP_REMOTE_SCOPES)
            .build()
        AuthorizationClient.openLoginActivity(activity, SpotifyConfig.AUTH_REQUEST_CODE, request)
    }

    fun handleAuthorizationResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != SpotifyConfig.AUTH_REQUEST_CODE) return
        val response = AuthorizationClient.getResponse(resultCode, data)
        when (response.type) {
            AuthorizationResponse.Type.TOKEN -> {
                val token = response.accessToken
                if (token.isNullOrBlank()) {
                    recordAuthFailure(response.error ?: "empty_token")
                    return
                }
                viewModelScope.launch { finishAuthorization(token) }
            }
            AuthorizationResponse.Type.ERROR -> {
                recordAuthFailure(response.error)
            }
            else -> {
                _session.update { it.copy(authInProgress = false) }
            }
        }
    }

    fun handleAuthRedirect(uri: Uri?) {
        if (uri == null) return
        if (uri.scheme != "nakarat" || uri.host != "callback") return
        spotify.handleOpenURI(uri.toString())
        val response = runCatching { AuthorizationResponse.fromUri(uri) }.getOrNull()
        if (response?.type == AuthorizationResponse.Type.TOKEN && !response.accessToken.isNullOrBlank()) {
            viewModelScope.launch { finishAuthorization(response.accessToken) }
            return
        }
        val token = transport.accessToken(uri.toString())
        if (!token.isNullOrBlank()) {
            viewModelScope.launch { finishAuthorization(token) }
            return
        }
        if (response?.type == AuthorizationResponse.Type.ERROR || transport.authorizationFailed(uri.toString())) {
            val detail = response?.error
                ?: uri.getQueryParameter("error")
                ?: uri.fragment
            recordAuthFailure(detail)
        }
    }

    fun appBecameActive() {
        spotify.appBecameActive()
        viewModelScope.launch {
            runCatching { spotify.refreshSnapshot() }
            spotify.tickProgress()
            scanController.syncFromRemote()
            if (requestedTrackConfirmedPlaying()) {
                _session.update { it.copy(playerError = null) }
            }
            if (_session.value.player.isPlaying && !_session.value.player.demo) {
                startProgressLoop()
            }
        }
    }

    /// Şimdi Oyna returns to the hidden player when Spotify still has a loaded track.
    /// Otherwise it opens the camera. This never plays, pauses, seeks, or reloads.
    fun playNow(onPlayer: () -> Unit, onScanner: () -> Unit) {
        if (playNowInFlight) return
        playNowInFlight = true
        viewModelScope.launch {
            try {
                if (settings.value.usesDemoPlayback) {
                    PlaybackDiagnostics.record("play now route=scanner reason=demo")
                    onScanner()
                    return@launch
                }
                val reading = spotify.readLivePlayback()
                PlaybackDiagnostics.record(com.nakarat.beta.player.PlayNowRouting.logLine(reading))
                if (com.nakarat.beta.player.PlayNowRouting.route(reading) == com.nakarat.beta.player.PlayNowRoute.PLAYER) {
                    resumeHiddenPlayer(reading)
                    onPlayer()
                } else {
                    onScanner()
                }
            } finally {
                playNowInFlight = false
            }
        }
    }

    private fun resumeHiddenPlayer(reading: com.nakarat.beta.player.LivePlaybackReading) {
        scanController.screen = ScanScreen.PLAYER
        scanController.syncFromRemote()
        _session.update {
            it.copy(
                player = PlayerUiState(
                    isPlaying = !reading.isPaused,
                    progressMs = reading.positionMs.toLong().coerceAtLeast(0L),
                    durationMs = reading.durationMs.toLong().coerceAtLeast(0L),
                    demo = false,
                    busy = false,
                ),
                playerError = null,
                scanError = null,
            )
        }
        if (!reading.isPaused) {
            startProgressLoop()
            startPreviewWatchIfNeeded()
        } else {
            progressJob?.cancel()
        }
    }

    fun openDetailedRules(context: Context) {
        rulesBrowseActive = true
        lastOpenedRulesURL = com.nakarat.beta.rules.DetailedRules.URL
        spotify.holdConnectionForRules(true)
        com.nakarat.beta.rules.DetailedRules.open(context)
    }

    fun rulesBrowserReturned() {
        if (!rulesBrowseActive) return
        rulesBrowseActive = false
        spotify.holdConnectionForRules(false)
    }

    fun appWentBackground() {
        if (rulesBrowseActive) return
        spotify.appWentBackground()
    }

    private suspend fun finishAuthorization(token: String) {
        spotify.applyToken(token)
        prefs.saveTokens(
            accessToken = token,
            refreshToken = "",
            expiryEpochMs = System.currentTimeMillis() + 3_600_000L,
        )
        prefs.setDemoMode(false)
        spotify.connectIfPossible()
        _session.update {
            it.copy(
                authInProgress = false,
                authError = false,
                authFailure = com.nakarat.beta.spotify.SpotifyAuthFailure.GENERIC,
                authCompletedTick = it.authCompletedTick + 1,
            )
        }
    }

    fun onQrScanned(raw: String, onReady: () -> Unit) {
        if (scanController.playInFlight || scanController.screen == ScanScreen.PLAYER) return
        val generation = ++playGeneration
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            scanController.demoMode = settings.value.usesDemoPlayback
            scanController.screen = ScanScreen.SCANNER
            _session.update {
                it.copy(resolvingScan = true, scanConfirmed = false, scanError = null, showNoDevice = false, playerError = null)
            }
            try {
                var accepted = false
                val playback = async {
                    scanController.handleScan(raw) {
                    if (generation != playGeneration) return@handleScan
                    accepted = true
                    currentTrackId = scanController.lastTrackId
                    lastPlayRequestTrackId = scanController.lastTrackId
                    _session.update {
                        it.copy(
                            resolvingScan = false,
                            scanConfirmed = true,
                            player = if (settings.value.usesDemoPlayback) {
                                PlayerUiState(
                                    isPlaying = true,
                                    progressMs = 0L,
                                    durationMs = HiddenPlayerLogic.DEMO_DURATION_MS.toLong(),
                                    demo = true,
                                    busy = false,
                                )
                            } else {
                                it.player.copy(
                                    isPlaying = spotify.snapshot.value.isPlaying,
                                    progressMs = spotify.snapshot.value.progressMs.toLong(),
                                    durationMs = spotify.snapshot.value.durationMs.toLong(),
                                    demo = false,
                                    busy = true,
                                )
                            },
                        )
                    }
                    if (!settings.value.usesDemoPlayback) {
                        startProgressLoop()
                    }
                    }
                }
                while (!accepted && playback.isActive) {
                    delay(10)
                }
                if (accepted && generation == playGeneration) {
                    delay(com.nakarat.beta.player.VinylSpin.SCAN_SUCCESS_MS)
                    if (generation == playGeneration &&
                        _session.value.scanError == null &&
                        scanController.screen == ScanScreen.PLAYER
                    ) {
                        onReady()
                    }
                }
                playback.await()
                _session.update { it.copy(scanConfirmed = false) }
                if (generation != playGeneration) return@launch
                val confirmed = requestedTrackConfirmedPlaying()
                if (confirmed) {
                    scanController.syncFromRemote()
                }
                _session.update {
                    it.copy(
                        resolvingScan = false,
                        scanError = if (scanController.screen == ScanScreen.PLAYER || confirmed) {
                            null
                        } else {
                            scanController.error
                        },
                        player = if (scanController.screen == ScanScreen.PLAYER) {
                            it.player.copy(
                                isPlaying = scanController.player.isPlaying || confirmed,
                                progressMs = scanController.player.progressMs.toLong().takeIf { ms -> ms > 0 }
                                    ?: it.player.progressMs,
                                durationMs = scanController.player.durationMs.toLong().takeIf { ms -> ms > 0 }
                                    ?: it.player.durationMs,
                                busy = false,
                                demo = settings.value.usesDemoPlayback,
                            )
                        } else {
                            it.player
                        },
                        playerError = when {
                            scanController.screen != ScanScreen.PLAYER -> null
                            confirmed -> null
                            else -> scanController.error
                        },
                    )
                }
                if (scanController.screen == ScanScreen.PLAYER && (scanController.error == null || confirmed)) {
                    if (settings.value.usesDemoPlayback) {
                        startDemoPlayback()
                    } else {
                        startProgressLoop()
                        startPreviewWatchIfNeeded()
                    }
                }
            } catch (_: IOException) {
                if (generation != playGeneration) return@launch
                _session.update { it.copy(resolvingScan = false, scanConfirmed = false, scanError = ScanError.OFFLINE) }
                scanDebouncer.release()
            } catch (_: Exception) {
                if (generation != playGeneration) return@launch
                if (requestedTrackConfirmedPlaying()) {
                    _session.update { it.copy(resolvingScan = false, playerError = null, scanError = null) }
                    startProgressLoop()
                    return@launch
                }
                _session.update { it.copy(resolvingScan = false, scanConfirmed = false, scanError = ScanError.PLAYBACK_FAILED) }
                scanDebouncer.release()
            }
        }
    }

    private suspend fun resolveTrackId(raw: String): String? {
        QrTrackParser.parseTrackId(raw)?.let { return it }
        if (!QrTrackParser.isShortLink(raw)) return null
        if (!isOnline()) throw IOException("offline")
        return withContext(Dispatchers.IO) { resolver.resolveToTrackId(raw) }
    }

    fun togglePlayPause() {
        viewModelScope.launch {
            val playing = _session.value.player.isPlaying
            if (_session.value.player.demo) {
                _session.update { it.copy(player = it.player.copy(isPlaying = !playing)) }
                if (!playing) startProgressLoop() else progressJob?.cancel()
                return@launch
            }
            try {
                if (playing) {
                    spotify.pause()
                    _session.update { it.copy(player = it.player.copy(isPlaying = false)) }
                    progressJob?.cancel()
                    previewJob?.cancel()
                } else {
                    spotify.resume()
                    val snapshot = spotify.snapshot.value
                    _session.update {
                        it.copy(
                            player = it.player.copy(
                                isPlaying = snapshot.isPlaying,
                                progressMs = snapshot.progressMs.toLong(),
                                durationMs = snapshot.durationMs.toLong().takeIf { ms -> ms > 0 }
                                    ?: it.player.durationMs,
                            ),
                            playerError = null,
                        )
                    }
                    startProgressLoop()
                    startPreviewWatchIfNeeded()
                }
            } catch (_: Exception) {
                if (requestedTrackConfirmedPlaying()) {
                    _session.update { it.copy(playerError = null) }
                } else {
                    _session.update { it.copy(playerError = ScanError.PLAYBACK_FAILED) }
                }
            }
        }
    }

    fun restartTrack() {
        viewModelScope.launch {
            if (_session.value.player.demo) {
                _session.update {
                    it.copy(player = it.player.copy(isPlaying = true, progressMs = 0L))
                }
                startProgressLoop()
                return@launch
            }
            try {
                spotify.restart()
                _session.update { it.copy(player = it.player.copy(isPlaying = true, progressMs = 0L)) }
                startProgressLoop()
                startPreviewWatchIfNeeded()
            } catch (_: Exception) {
                val trackId = currentTrackId ?: return@launch
                runCatching { spotify.play(trackId) }
            }
        }
    }

    fun retryLastTrack(onReady: () -> Unit) {
        val trackId = lastPlayRequestTrackId ?: return
        viewModelScope.launch {
            _session.update { it.copy(scanError = null, showNoDevice = false, playerError = null, resolvingScan = true) }
            try {
                spotify.play(trackId)
                _session.update {
                    it.copy(
                        resolvingScan = false,
                        player = it.player.copy(isPlaying = true, busy = false),
                    )
                }
                startProgressLoop()
                startPreviewWatchIfNeeded()
                onReady()
            } catch (_: Exception) {
                if (spotify.confirmRequestedTrackPlaying(trackId) || requestedTrackConfirmedPlaying()) {
                    _session.update {
                        it.copy(resolvingScan = false, player = it.player.copy(isPlaying = true), playerError = null)
                    }
                    startProgressLoop()
                    onReady()
                    return@launch
                }
                _session.update {
                    it.copy(resolvingScan = false, playerError = ScanError.PLAYBACK_FAILED)
                }
            }
        }
    }

    fun leavePlayer() {
        playGeneration += 1
        scanJob?.cancel()
        scanJob = null
        progressJob?.cancel()
        previewJob?.cancel()
        scanDebouncer.reset()
        scanController.leavePlayer(toScanner = true)
        _session.update { it.copy(player = PlayerUiState(), playerError = null, scanError = null) }
        PlaybackDiagnostics.record("error banner cleared: scanner opened")
    }

    private fun startDemoPlayback() {
        _session.update {
            it.copy(
                player = PlayerUiState(
                    isPlaying = true,
                    progressMs = 0L,
                    durationMs = HiddenPlayerLogic.DEMO_DURATION_MS.toLong(),
                    demo = true,
                ),
            )
        }
        startProgressLoop()
        startPreviewWatchIfNeeded()
    }

    private fun startProgressLoop() {
        if (progressJob?.isActive == true) return
        progressJob = viewModelScope.launch {
            var ticks = 0
            while (isActive && _session.value.player.isPlaying) {
                delay(250)
                ticks += 1
                if (_session.value.player.demo) {
                    _session.update { state ->
                        val next = HiddenPlayerLogic.tickDemo(
                            progressMs = state.player.progressMs.toInt(),
                            durationMs = state.player.durationMs.toInt(),
                            stepMs = 250,
                        )
                        state.copy(player = state.player.copy(progressMs = next.toLong()))
                    }
                } else {
                    spotify.tickProgress()
                    if (ticks % 4 == 0) {
                        runCatching { spotify.refreshSnapshot() }
                    }
                    val snapshot = spotify.snapshot.value
                    _session.update { state ->
                        state.copy(
                            player = state.player.copy(
                                isPlaying = snapshot.isPlaying,
                                progressMs = snapshot.progressMs.toLong(),
                                durationMs = snapshot.durationMs.toLong().takeIf { it > 0 }
                                    ?: state.player.durationMs,
                            ),
                            playerError = if (requestedTrackConfirmedPlaying()) null else state.playerError,
                        )
                    }
                }
            }
        }
    }

    private fun requestedTrackConfirmedPlaying(): Boolean =
        spotify.isPlayingRequestedTrack || spotify.hasConfirmedPlayback

    private fun startPreviewWatchIfNeeded() {
        previewJob?.cancel()
        if (settings.value.gameMode != GameMode.SHORT_PREVIEWS) return
        previewJob = viewModelScope.launch {
            delay(30_000)
            if (_session.value.player.isPlaying) {
                togglePlayPause()
            }
        }
    }

    fun openSpotifyStore() {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.spotify.music")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val web = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=com.spotify.music"),
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val app = getApplication<Application>()
        val launch: () -> Unit = {
            runCatching { app.startActivity(market) }.onFailure { runCatching { app.startActivity(web) } }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            launch()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post(launch)
        }
    }

    private fun recordAuthFailure(raw: String?, installed: Boolean = true) {
        val detail = raw?.trim().orEmpty().ifBlank { "unknown" }
        PlaybackDiagnostics.record("auth error $detail")
        val failure = com.nakarat.beta.spotify.SpotifyAuthErrorMapper.classify(detail, installed)
        _session.update {
            it.copy(
                authInProgress = false,
                authError = true,
                authFailure = failure,
            )
        }
    }

    private fun isOnline(): Boolean {
        val cm = getApplication<Application>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
