package com.nakarat.beta.player

enum class PlaybackPhase {
    IDLE,
    PROBING_CONNECTION,
    WAKING_SPOTIFY,
    WAITING_FOR_SPOTIFY_RETURN,
    RECONNECTING,
    ISSUING_PLAY,
    CONFIRMING_PLAYBACK,
    PLAYING,
    FAILED,
}

sealed class PlaybackEvent {
    data class Scan(val connected: Boolean, val hasToken: Boolean) : PlaybackEvent()
    data object ConnectSucceeded : PlaybackEvent()
    data object ConnectFailed : PlaybackEvent()
    data object WakeAccepted : PlaybackEvent()
    data object WakeRejected : PlaybackEvent()
    data object SpotifyReturned : PlaybackEvent()
    data object RequestedTrackPlaying : PlaybackEvent()
    data object RequestedTrackNotReady : PlaybackEvent()
    data object PlayCallbackFailed : PlaybackEvent()
    data object RetriesExhausted : PlaybackEvent()
}

object ColdStartPlaybackMachine {
    /**
     * Cold start means Spotify is not reachable over App Remote.
     * A stored token is not enough: connect() cannot wake a killed Spotify.
     * The scanned track URI must be used to wake Spotify.
     */
    fun reduce(phase: PlaybackPhase, event: PlaybackEvent): PlaybackPhase {
        return when {
            phase == PlaybackPhase.IDLE && event is PlaybackEvent.Scan && event.connected ->
                PlaybackPhase.ISSUING_PLAY
            phase == PlaybackPhase.IDLE && event is PlaybackEvent.Scan && !event.connected && event.hasToken ->
                PlaybackPhase.PROBING_CONNECTION
            phase == PlaybackPhase.IDLE && event is PlaybackEvent.Scan && !event.connected && !event.hasToken ->
                PlaybackPhase.WAKING_SPOTIFY

            phase == PlaybackPhase.PROBING_CONNECTION && event == PlaybackEvent.ConnectSucceeded ->
                PlaybackPhase.ISSUING_PLAY
            phase == PlaybackPhase.PROBING_CONNECTION && event == PlaybackEvent.ConnectFailed ->
                PlaybackPhase.WAKING_SPOTIFY

            phase == PlaybackPhase.WAKING_SPOTIFY && event == PlaybackEvent.WakeAccepted ->
                PlaybackPhase.WAITING_FOR_SPOTIFY_RETURN
            phase == PlaybackPhase.WAKING_SPOTIFY && event == PlaybackEvent.WakeRejected ->
                PlaybackPhase.FAILED

            phase == PlaybackPhase.WAITING_FOR_SPOTIFY_RETURN && event == PlaybackEvent.SpotifyReturned ->
                PlaybackPhase.RECONNECTING
            phase == PlaybackPhase.WAITING_FOR_SPOTIFY_RETURN && event == PlaybackEvent.ConnectSucceeded ->
                PlaybackPhase.CONFIRMING_PLAYBACK

            phase == PlaybackPhase.RECONNECTING && event == PlaybackEvent.ConnectSucceeded ->
                PlaybackPhase.CONFIRMING_PLAYBACK
            phase == PlaybackPhase.RECONNECTING && event == PlaybackEvent.ConnectFailed ->
                PlaybackPhase.RECONNECTING
            phase == PlaybackPhase.RECONNECTING && event == PlaybackEvent.RetriesExhausted ->
                PlaybackPhase.FAILED

            phase == PlaybackPhase.ISSUING_PLAY && event == PlaybackEvent.RequestedTrackPlaying ->
                PlaybackPhase.PLAYING
            phase == PlaybackPhase.ISSUING_PLAY && event == PlaybackEvent.PlayCallbackFailed ->
                PlaybackPhase.CONFIRMING_PLAYBACK
            phase == PlaybackPhase.ISSUING_PLAY && event == PlaybackEvent.RequestedTrackNotReady ->
                PlaybackPhase.CONFIRMING_PLAYBACK

            phase == PlaybackPhase.CONFIRMING_PLAYBACK && event == PlaybackEvent.RequestedTrackPlaying ->
                PlaybackPhase.PLAYING
            phase == PlaybackPhase.CONFIRMING_PLAYBACK && event == PlaybackEvent.RequestedTrackNotReady ->
                PlaybackPhase.ISSUING_PLAY
            phase == PlaybackPhase.CONFIRMING_PLAYBACK && event == PlaybackEvent.RetriesExhausted ->
                PlaybackPhase.FAILED

            phase == PlaybackPhase.PLAYING && event is PlaybackEvent.Scan && event.connected ->
                PlaybackPhase.ISSUING_PLAY
            phase == PlaybackPhase.PLAYING && event is PlaybackEvent.Scan && !event.connected ->
                PlaybackPhase.PROBING_CONNECTION

            else -> phase
        }
    }

    /** The error banner is allowed only after the machine has given up. */
    fun mayShowPlaybackError(phase: PlaybackPhase): Boolean = phase == PlaybackPhase.FAILED
}
