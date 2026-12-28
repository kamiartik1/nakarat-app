package com.nakarat.beta.player

enum class PlayNowRoute {
    PLAYER,
    SCANNER,
}

/** Live Spotify transport used only to decide where Şimdi Oyna goes. */
data class LivePlaybackReading(
    val connected: Boolean,
    val trackURI: String,
    val isPaused: Boolean,
    val positionMs: Int,
    val durationMs: Int,
) {
    companion object {
        val disconnected = LivePlaybackReading(
            connected = false,
            trackURI = "",
            isPaused = true,
            positionMs = 0,
            durationMs = 0,
        )
    }
}

object PlayNowRouting {
    /**
     * A track is loaded when App Remote is connected and Spotify still has that
     * track short of its end, whether it is playing or paused.
     */
    fun route(reading: LivePlaybackReading): PlayNowRoute {
        if (!reading.connected) return PlayNowRoute.SCANNER
        if (reading.trackURI.trim().isEmpty()) return PlayNowRoute.SCANNER
        if (reading.durationMs > 0 && reading.positionMs >= reading.durationMs) {
            return PlayNowRoute.SCANNER
        }
        return PlayNowRoute.PLAYER
    }

    fun reason(reading: LivePlaybackReading): String = when {
        !reading.connected -> "disconnected"
        reading.trackURI.trim().isEmpty() -> "no track"
        reading.durationMs > 0 && reading.positionMs >= reading.durationMs -> "finished"
        reading.isPaused -> "paused"
        else -> "playing"
    }

    fun logLine(reading: LivePlaybackReading): String {
        val route = if (route(reading) == PlayNowRoute.PLAYER) "player" else "scanner"
        return "play now route=$route reason=${reason(reading)} connected=${reading.connected} paused=${reading.isPaused} pos=${reading.positionMs} dur=${reading.durationMs}"
    }
}
