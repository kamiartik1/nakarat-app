package com.nakarat.beta.spotify

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.nakarat.beta.MainActivity
import com.nakarat.beta.player.PlaybackObservation
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.protocol.types.PlayerState
import com.spotify.sdk.android.auth.AuthorizationResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Live Spotify Android SDK transport. */
class SpotifyAppRemoteTransport(
    context: Context,
) : SpotifyTransport {
    private val appContext = context.applicationContext
    private var remote: SpotifyAppRemote? = null
    private var connectGeneration = 0
    private var subscribedToPlayerState = false
    var lastConnectError: String? = null
        private set

    override var isConnected: Boolean = false
        private set

    override var accessToken: String? = null

    override var onConnected: (() -> Unit)? = null
    override var onConnectFailed: (() -> Unit)? = null
    override var onDisconnected: (() -> Unit)? = null
    override var onPlayerState: ((PlaybackObservation) -> Unit)? = null

    override fun connect() = connect(showAuthView = false)

    override fun connect(showAuthView: Boolean) {
        val generation = ++connectGeneration
        val params = ConnectionParams.Builder(SpotifyConfig.CLIENT_ID)
            .setRedirectUri(SpotifyConfig.REDIRECT_URI)
            .showAuthView(showAuthView)
            .build()
        SpotifyAppRemote.connect(
            appContext,
            params,
            object : Connector.ConnectionListener {
                override fun onConnected(spotifyAppRemote: SpotifyAppRemote) {
                    if (generation != connectGeneration) {
                        SpotifyAppRemote.disconnect(spotifyAppRemote)
                        return
                    }
                    remote = spotifyAppRemote
                    isConnected = spotifyAppRemote.isConnected
                    subscribedToPlayerState = false
                    subscribeToPlayerState()
                    onConnected?.invoke()
                }

                override fun onFailure(throwable: Throwable) {
                    if (generation != connectGeneration) return
                    remote = null
                    isConnected = false
                    lastConnectError = throwable.message ?: throwable.javaClass.simpleName
                    PlaybackDiagnostics.record("connect failed $lastConnectError")
                    onConnectFailed?.invoke()
                }
            },
        )
    }

    override fun disconnect() {
        connectGeneration += 1
        subscribedToPlayerState = false
        remote?.let { SpotifyAppRemote.disconnect(it) }
        remote = null
        if (isConnected) {
            isConnected = false
            onDisconnected?.invoke()
        } else {
            isConnected = false
        }
    }

    override suspend fun authorizeAndPlayURI(uri: String): Boolean = withContext(Dispatchers.Main) {
        if (!SpotifyAppRemote.isSpotifyInstalled(appContext)) {
            return@withContext false
        }
        val playIntent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            setPackage("com.spotify.music")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            appContext.startActivity(playIntent)
            true
        }.getOrDefault(false)
        if (!launched) {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val fallbackLaunched = runCatching {
                appContext.startActivity(fallback)
                true
            }.getOrDefault(false)
            if (!fallbackLaunched) return@withContext false
        }
        true
    }

    override fun returnToForeground() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { returnToForeground() }
            return
        }
        val back = Intent(appContext, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
        }
        runCatching { appContext.startActivity(back) }
    }

    override suspend fun play(uri: String): Exception? {
        val player = remote?.playerApi
        if (player == null) {
            PlaybackDiagnostics.record("play playerAPI nil connected=$isConnected")
            return SpotifyRemoteException(SpotifyRemoteError.NOT_CONNECTED)
        }
        return awaitCall {
            player.play(uri)
                .setResultCallback { resume(null) }
                .setErrorCallback { resume(asException(it)) }
        }
    }

    override suspend fun pause() {
        val player = remote?.playerApi ?: return
        awaitCall {
            player.pause()
                .setResultCallback { resume(null) }
                .setErrorCallback { resume(null) }
        }
    }

    override suspend fun resume() {
        val player = remote?.playerApi
        if (player == null) {
            PlaybackDiagnostics.record("resume playerAPI nil connected=$isConnected")
            throw SpotifyRemoteException(SpotifyRemoteError.NOT_CONNECTED)
        }
        val error = awaitCall {
            player.resume()
                .setResultCallback { resume(null) }
                .setErrorCallback { resume(asException(it)) }
        }
        if (error != null) throw error
    }

    override suspend fun seekToStart() {
        val player = remote?.playerApi ?: throw SpotifyRemoteException(SpotifyRemoteError.NOT_CONNECTED)
        val error = awaitCall {
            player.seekTo(0)
                .setResultCallback { resume(null) }
                .setErrorCallback { resume(asException(it)) }
        }
        if (error != null) throw error
    }

    override suspend fun fetchPlayerState(): PlaybackObservation? {
        if (!isConnected) return null
        val player = remote?.playerApi
        if (player == null) {
            PlaybackDiagnostics.record("playerState fetch playerAPI nil")
            return null
        }
        val observed = withTimeoutOrNull(1_200L) {
            suspendCancellableCoroutine { continuation ->
                player.getPlayerState()
                    .setResultCallback { state ->
                        if (continuation.isActive) continuation.resume(observation(state))
                    }
                    .setErrorCallback { error ->
                        PlaybackDiagnostics.record("playerState fetch error ${error.message}")
                        if (continuation.isActive) continuation.resume(null)
                    }
            }
        }
        if (observed == null) {
            PlaybackDiagnostics.record("playerState fetch timeout")
        }
        return observed
    }

    override fun subscribeToPlayerState() {
        if (subscribedToPlayerState) return
        val playerApi = remote?.playerApi
        if (playerApi == null) {
            if (isConnected) {
                PlaybackDiagnostics.record("playerState subscribe playerAPI nil")
            }
            return
        }
        subscribedToPlayerState = true
        playerApi.subscribeToPlayerState()
            .setEventCallback { state ->
                observation(state)?.let { onPlayerState?.invoke(it) }
            }
            .setErrorCallback { error ->
                PlaybackDiagnostics.record("playerState subscribe error ${error.message}")
            }
    }

    override fun accessToken(fromUri: String): String? {
        val parsed = runCatching { AuthorizationResponse.fromUri(Uri.parse(fromUri)) }.getOrNull()
        val token = parsed?.accessToken
        if (!token.isNullOrBlank()) return token
        val uri = Uri.parse(fromUri)
        val fragment = uri.fragment.orEmpty()
        val fromFragment = fragment.split('&')
            .mapNotNull {
                val parts = it.split('=', limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }
            .toMap()["access_token"]
        return fromFragment?.takeIf { it.isNotBlank() }
            ?: uri.getQueryParameter("access_token")?.takeIf { it.isNotBlank() }
    }

    override fun authorizationFailed(fromUri: String): Boolean {
        val parsed = runCatching { AuthorizationResponse.fromUri(Uri.parse(fromUri)) }.getOrNull()
        if (!parsed?.error.isNullOrBlank()) return true
        val uri = Uri.parse(fromUri)
        return !uri.getQueryParameter("error").isNullOrBlank() ||
            uri.fragment.orEmpty().contains("error=")
    }

    private fun observation(state: PlayerState?): PlaybackObservation? {
        val track = state?.track ?: return null
        val uri = track.uri ?: return null
        return PlaybackObservation(
            trackURI = uri,
            isPaused = state.isPaused,
            positionMs = state.playbackPosition.toInt(),
            durationMs = track.duration.toInt(),
            sampledAtMs = System.currentTimeMillis(),
        )
    }

    private suspend fun awaitCall(block: CallScope.() -> Unit): Exception? = withTimeoutOrNull(4_000L) {
        suspendCancellableCoroutine { continuation ->
            val scope = CallScope { value ->
                if (continuation.isActive) continuation.resume(value)
            }
            scope.block()
        }
    } ?: Exception("Spotify play callback timed out")

    private fun asException(error: Throwable): Exception =
        error as? Exception ?: Exception(error.message ?: "spotify")

    private class CallScope(private val deliver: (Exception?) -> Unit) {
        fun resume(value: Exception?) = deliver(value)
    }
}
