package com.nakarat.beta

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nakarat.beta.data.AppLanguage
import com.nakarat.beta.data.AppPreferences
import com.nakarat.beta.data.AppSettings
import com.nakarat.beta.data.GameMode
import com.nakarat.beta.data.PlaybackSnapshot
import com.nakarat.beta.data.ScanError
import com.nakarat.beta.qr.QrTrackParser
import com.nakarat.beta.qr.ScanDebouncer
import com.nakarat.beta.qr.ShortUrlResolver
import com.nakarat.beta.spotify.Pkce
import com.nakarat.beta.spotify.PlayerResult
import com.nakarat.beta.spotify.SpotifyAuthManager
import com.nakarat.beta.spotify.SpotifyPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val scanError: ScanError? = null,
    val authInProgress: Boolean = false,
    val authError: Boolean = false,
    val player: PlayerUiState = PlayerUiState(),
    val showNoDevice: Boolean = false,
    val authCompletedTick: Int = 0,
)

class NakaratViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences(application)
    private val auth = SpotifyAuthManager()
    private val player = SpotifyPlayer()
    private val resolver = ShortUrlResolver()
    val scanDebouncer = ScanDebouncer()
    private val authMutex = Mutex()
    private val playMutex = Mutex()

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
                }
            }
        }
    }

    private var currentTrackId: String? = null
    private var progressJob: Job? = null
    private var previewJob: Job? = null
    private var lastHandledAuthCode: String? = null
    private var lastPlayRequestTrackId: String? = null

    fun setLanguage(language: AppLanguage) = viewModelScope.launch { prefs.setLanguage(language) }
    fun setRegion(region: String) = viewModelScope.launch { prefs.setRegion(region) }
    fun setDemoMode(enabled: Boolean) = viewModelScope.launch { prefs.setDemoMode(enabled) }
    fun setGameMode(mode: GameMode) = viewModelScope.launch { prefs.setGameMode(mode) }
    fun completeOnboarding() = viewModelScope.launch { prefs.setOnboardingComplete(true) }

    fun saveClientId(clientId: String) = viewModelScope.launch {
        prefs.setSpotifyClientId(clientId.ifBlank { com.nakarat.beta.data.DEFAULT_SPOTIFY_CLIENT_ID })
    }

    fun disconnectSpotify() = viewModelScope.launch { prefs.disconnectSpotify() }

    fun clearScanError() {
        _session.update { it.copy(scanError = null, showNoDevice = false) }
        scanDebouncer.release()
    }

    fun clearAuthError() {
        _session.update { it.copy(authError = false) }
    }

    suspend fun prepareSpotifyAuthUrl(): String? {
        val clientId = settings.value.spotifyClientId.trim()
        if (clientId.isBlank()) {
            _session.update { it.copy(authError = true) }
            return null
        }
        if (!isOnline()) {
            _session.update { it.copy(scanError = ScanError.OFFLINE) }
            return null
        }
        val verifier = Pkce.generateVerifier()
        prefs.savePkceVerifier(verifier)
        _session.update { it.copy(authInProgress = true, authError = false) }
        return auth.buildAuthorizeUrl(clientId, Pkce.challengeS256(verifier))
    }

    fun handleAuthRedirect(uri: Uri?) {
        if (uri == null) return
        if (uri.scheme != "nakarat" || uri.host != "callback") return
        val error = uri.getQueryParameter("error")
        val code = uri.getQueryParameter("code")
        if (!error.isNullOrBlank()) {
            _session.update { it.copy(authInProgress = false, authError = true) }
            return
        }
        if (code.isNullOrBlank()) return
        if (code == lastHandledAuthCode) return
        lastHandledAuthCode = code
        viewModelScope.launch { exchangeAuthCode(code) }
    }

    private suspend fun exchangeAuthCode(code: String) {
        authMutex.withLock {
            _session.update { it.copy(authInProgress = true, authError = false) }
            try {
                val verifier = prefs.readPkceVerifier()
                val clientId = settings.value.spotifyClientId
                if (verifier.isNullOrBlank() || clientId.isBlank()) {
                    _session.update { it.copy(authInProgress = false, authError = true) }
                    return
                }
                val tokens = withContext(Dispatchers.IO) {
                    auth.exchangeCode(clientId, code, verifier)
                }
                val displayName = withContext(Dispatchers.IO) {
                    runCatching { auth.fetchDisplayName(tokens.accessToken) }.getOrNull()
                }
                prefs.saveTokens(
                    accessToken = tokens.accessToken,
                    refreshToken = tokens.refreshToken,
                    expiryEpochMs = System.currentTimeMillis() + tokens.expiresInSec * 1000L,
                    displayName = displayName,
                )
                prefs.setDemoMode(false)
                prefs.clearPkceVerifier()
                _session.update {
                    it.copy(
                        authInProgress = false,
                        authError = false,
                        authCompletedTick = it.authCompletedTick + 1,
                    )
                }
            } catch (_: IOException) {
                _session.update { it.copy(authInProgress = false, scanError = ScanError.OFFLINE) }
            } catch (_: Exception) {
                _session.update { it.copy(authInProgress = false, authError = true) }
            }
        }
    }

    fun onQrScanned(raw: String, onReady: () -> Unit) {
        if (!scanDebouncer.tryAcquire(raw)) return
        viewModelScope.launch {
            _session.update { it.copy(resolvingScan = true, scanError = null, showNoDevice = false) }
            try {
                val trackId = resolveTrackId(raw)
                if (trackId == null) {
                    val error = if (QrTrackParser.isNakaratShortUrl(raw)) {
                        ScanError.SHORT_URL_FAILED
                    } else {
                        ScanError.UNREADABLE
                    }
                    _session.update { it.copy(resolvingScan = false, scanError = error) }
                    scanDebouncer.release()
                    return@launch
                }
                val started = startPlayback(trackId)
                _session.update { it.copy(resolvingScan = false) }
                if (started) {
                    onReady()
                } else {
                    scanDebouncer.release()
                }
            } catch (_: IOException) {
                _session.update { it.copy(resolvingScan = false, scanError = ScanError.OFFLINE) }
                scanDebouncer.release()
            } catch (_: Exception) {
                _session.update { it.copy(resolvingScan = false, scanError = ScanError.PLAYBACK_FAILED) }
                scanDebouncer.release()
            }
        }
    }

    private suspend fun resolveTrackId(raw: String): String? {
        QrTrackParser.parseTrackId(raw)?.let { return it }
        if (!QrTrackParser.isNakaratShortUrl(raw)) return null
        if (!isOnline()) throw IOException("offline")
        return withContext(Dispatchers.IO) { resolver.resolveToTrackId(raw) }
    }

    private suspend fun startPlayback(trackId: String): Boolean = playMutex.withLock {
        currentTrackId = trackId
        lastPlayRequestTrackId = trackId
        val current = settings.value
        if (current.usesDemoPlayback) {
            startDemoPlayback()
            return true
        }
        if (!current.isSpotifyConnected) {
            _session.update { it.copy(scanError = ScanError.NEED_SPOTIFY) }
            return false
        }
        if (!isOnline()) {
            _session.update { it.copy(scanError = ScanError.OFFLINE) }
            return false
        }
        val token = validAccessToken() ?: run {
            _session.update { it.copy(scanError = ScanError.SPOTIFY_AUTH) }
            return false
        }
        return when (val result = withAuthRetry(token) { player.playTrack(it, trackId) }) {
            PlayerResult.Ok -> {
                _session.update {
                    it.copy(
                        player = PlayerUiState(isPlaying = true, demo = false, busy = false),
                        showNoDevice = false,
                    )
                }
                startProgressLoop()
                startPreviewWatchIfNeeded()
                true
            }
            PlayerResult.NoDevice -> {
                _session.update { it.copy(showNoDevice = true, scanError = ScanError.NO_DEVICE) }
                false
            }
            PlayerResult.Unauthorized -> {
                _session.update { it.copy(scanError = ScanError.SPOTIFY_AUTH) }
                false
            }
            PlayerResult.PremiumRequired -> {
                _session.update { it.copy(scanError = ScanError.SPOTIFY_PREMIUM) }
                false
            }
            is PlayerResult.Error -> {
                _session.update { it.copy(scanError = ScanError.PLAYBACK_FAILED) }
                false
            }
        }
    }

    fun togglePlayPause() {
        viewModelScope.launch {
            val playing = _session.value.player.isPlaying
            if (_session.value.player.demo) {
                _session.update { it.copy(player = it.player.copy(isPlaying = !playing)) }
                if (!playing) startProgressLoop() else progressJob?.cancel()
                return@launch
            }
            val token = validAccessToken() ?: run {
                _session.update { it.copy(scanError = ScanError.SPOTIFY_AUTH) }
                return@launch
            }
            val result = withAuthRetry(token) { access ->
                if (playing) player.pause(access) else player.resume(access)
            }
            when (result) {
                PlayerResult.Ok -> {
                    _session.update { it.copy(player = it.player.copy(isPlaying = !playing)) }
                    if (!playing) startProgressLoop() else progressJob?.cancel()
                }
                PlayerResult.NoDevice -> _session.update { it.copy(showNoDevice = true, scanError = ScanError.NO_DEVICE) }
                PlayerResult.Unauthorized -> _session.update { it.copy(scanError = ScanError.SPOTIFY_AUTH) }
                PlayerResult.PremiumRequired -> _session.update { it.copy(scanError = ScanError.SPOTIFY_PREMIUM) }
                is PlayerResult.Error -> _session.update { it.copy(scanError = ScanError.PLAYBACK_FAILED) }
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
            val trackId = currentTrackId ?: return@launch
            val token = validAccessToken() ?: return@launch
            val result = withAuthRetry(token) { player.restart(it) }
            if (result != PlayerResult.Ok) {
                withAuthRetry(token) { player.playTrack(it, trackId) }
            }
            _session.update { it.copy(player = it.player.copy(isPlaying = true, progressMs = 0L)) }
            startProgressLoop()
            startPreviewWatchIfNeeded()
        }
    }

    fun retryLastTrack(onReady: () -> Unit) {
        val trackId = lastPlayRequestTrackId ?: return
        viewModelScope.launch {
            _session.update { it.copy(scanError = null, showNoDevice = false, resolvingScan = true) }
            val started = startPlayback(trackId)
            _session.update { it.copy(resolvingScan = false) }
            if (started) onReady()
        }
    }

    fun leavePlayer() {
        progressJob?.cancel()
        previewJob?.cancel()
        scanDebouncer.reset()
        if (!_session.value.player.demo && settings.value.isSpotifyConnected) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    val token = settings.value.accessToken
                    if (token.isNotBlank()) player.pause(token)
                }
            }
        }
        _session.update { it.copy(player = PlayerUiState()) }
    }

    private fun startDemoPlayback() {
        _session.update {
            it.copy(
                player = PlayerUiState(
                    isPlaying = true,
                    progressMs = 0L,
                    durationMs = 208_000L,
                    demo = true,
                ),
            )
        }
        startProgressLoop()
        startPreviewWatchIfNeeded()
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (isActive && _session.value.player.isPlaying) {
                delay(500)
                if (_session.value.player.demo) {
                    _session.update { state ->
                        val next = (state.player.progressMs + 500).coerceAtMost(state.player.durationMs)
                        state.copy(player = state.player.copy(progressMs = next))
                    }
                } else {
                    val token = settings.value.accessToken
                    if (token.isBlank()) continue
                    val snapshot = withContext(Dispatchers.IO) {
                        runCatching { player.currentlyPlaying(token) }.getOrNull()
                    }
                    if (snapshot != null) {
                        applySnapshot(snapshot)
                    }
                }
            }
        }
    }

    private fun applySnapshot(snapshot: PlaybackSnapshot) {
        _session.update {
            it.copy(
                player = it.player.copy(
                    isPlaying = snapshot.isPlaying,
                    progressMs = snapshot.progressMs,
                    durationMs = snapshot.durationMs.takeIf { d -> d > 0 } ?: it.player.durationMs,
                ),
            )
        }
    }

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

    private suspend fun validAccessToken(): String? {
        val current = settings.value
        val now = System.currentTimeMillis()
        if (current.accessToken.isNotBlank() && current.tokenExpiryEpochMs - 30_000 > now) {
            return current.accessToken
        }
        if (current.refreshToken.isBlank() || current.spotifyClientId.isBlank()) {
            return current.accessToken.takeIf { it.isNotBlank() }
        }
        return try {
            val refreshed = withContext(Dispatchers.IO) {
                auth.refresh(current.spotifyClientId, current.refreshToken)
            }
            prefs.saveTokens(
                accessToken = refreshed.accessToken,
                refreshToken = refreshed.refreshToken.ifBlank { current.refreshToken },
                expiryEpochMs = System.currentTimeMillis() + refreshed.expiresInSec * 1000L,
            )
            refreshed.accessToken
        } catch (_: IOException) {
            _session.update { it.copy(scanError = ScanError.OFFLINE) }
            null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun withAuthRetry(
        token: String,
        block: (String) -> PlayerResult,
    ): PlayerResult {
        return try {
            val first = withContext(Dispatchers.IO) { block(token) }
            if (first != PlayerResult.Unauthorized) return first
            val refreshed = forceRefreshAccessToken() ?: return PlayerResult.Unauthorized
            withContext(Dispatchers.IO) { block(refreshed) }
        } catch (_: IOException) {
            _session.update { it.copy(scanError = ScanError.OFFLINE) }
            PlayerResult.Error(-1, "offline")
        }
    }

    private suspend fun forceRefreshAccessToken(): String? {
        val current = settings.value
        if (current.refreshToken.isBlank() || current.spotifyClientId.isBlank()) return null
        return try {
            val refreshed = withContext(Dispatchers.IO) {
                auth.refresh(current.spotifyClientId, current.refreshToken)
            }
            prefs.saveTokens(
                accessToken = refreshed.accessToken,
                refreshToken = refreshed.refreshToken.ifBlank { current.refreshToken },
                expiryEpochMs = System.currentTimeMillis() + refreshed.expiresInSec * 1000L,
            )
            refreshed.accessToken
        } catch (_: IOException) {
            _session.update { it.copy(scanError = ScanError.OFFLINE) }
            null
        } catch (_: Exception) {
            null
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
