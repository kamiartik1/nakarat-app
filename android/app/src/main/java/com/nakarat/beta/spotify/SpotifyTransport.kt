package com.nakarat.beta.spotify

import com.nakarat.beta.player.PlaybackObservation

/**
 * App Remote and the wake-Spotify call, isolated so tests can drive a fake Spotify.
 */
interface SpotifyTransport {
    val isConnected: Boolean
    var accessToken: String?

    var onConnected: (() -> Unit)?
    var onConnectFailed: (() -> Unit)?
    var onDisconnected: (() -> Unit)?
    var onPlayerState: ((PlaybackObservation) -> Unit)?

    fun connect()
    fun connect(showAuthView: Boolean)
    fun disconnect()

    /** Wakes Spotify if needed and asks it to play [uri]. Returns false when Spotify is not installed. */
    suspend fun authorizeAndPlayURI(uri: String): Boolean

    /** Returns a callback error, if the App Remote play call reported one. */
    suspend fun play(uri: String): Exception?

    suspend fun pause()
    suspend fun resume()
    suspend fun seekToStart()
    suspend fun fetchPlayerState(): PlaybackObservation?
    fun subscribeToPlayerState()
    fun accessToken(fromUri: String): String?
    fun authorizationFailed(fromUri: String): Boolean

    /** Brings Nakarat back after Spotify has been woken. Tests can ignore this. */
    fun returnToForeground() {}
}

enum class SpotifyRemoteError {
    NOT_INSTALLED,
    AUTH_FAILED,
    NOT_CONNECTED,
    PREMIUM_REQUIRED,
    PLAY_FAILED,
    CANCELLED,
}

class SpotifyRemoteException(val reason: SpotifyRemoteError) : Exception(reason.name)
