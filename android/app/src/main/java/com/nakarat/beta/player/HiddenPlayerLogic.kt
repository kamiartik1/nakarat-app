package com.nakarat.beta.player

import com.nakarat.beta.data.GameMode

data class HiddenPlaybackSnapshot(
    val isPlaying: Boolean,
    val progressMs: Int,
    val durationMs: Int,
) {
    companion object {
        val idle = HiddenPlaybackSnapshot(isPlaying = false, progressMs = 0, durationMs = 0)
    }
}

object HiddenPlayerLogic {
    const val PREVIEW_LIMIT_MS = 30_000
    const val DEMO_DURATION_MS = 208_000

    fun snapshot(isPaused: Boolean, positionMs: Int, durationMs: Int): HiddenPlaybackSnapshot =
        HiddenPlaybackSnapshot(
            isPlaying = !isPaused,
            progressMs = positionMs.coerceAtLeast(0),
            durationMs = durationMs.coerceAtLeast(0),
        )

    fun visibleMetadata(title: String?, artist: String?, album: String?, year: String?): List<String> {
        @Suppress("UNUSED_VARIABLE")
        val ignored = listOf(title, artist, album, year)
        return emptyList()
    }

    fun progressFraction(snapshot: HiddenPlaybackSnapshot): Double {
        if (snapshot.durationMs <= 0) return 0.08
        return (snapshot.progressMs.toDouble() / snapshot.durationMs.toDouble()).coerceAtMost(1.0)
    }

    fun formatTime(ms: Int): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val minutes = total / 60
        val seconds = total % 60
        return "%d:%02d".format(minutes, seconds)
    }

    fun shouldStopPreview(elapsedMs: Int, mode: GameMode): Boolean =
        mode == GameMode.SHORT_PREVIEWS && elapsedMs >= PREVIEW_LIMIT_MS

    fun tickDemo(progressMs: Int, durationMs: Int, stepMs: Int = 500): Int {
        val cap = if (durationMs > 0) durationMs else DEMO_DURATION_MS
        return (progressMs + stepMs).coerceAtMost(cap)
    }

    fun tickLive(progressMs: Int, durationMs: Int, stepMs: Int): Int {
        val next = (progressMs + stepMs.coerceAtLeast(0)).coerceAtLeast(0)
        return if (durationMs > 0) next.coerceAtMost(durationMs) else next
    }

    fun statusLabel(isPlaying: Boolean, playing: String, paused: String): String =
        if (isPlaying) playing else paused
}

object VinylSpin {
    const val REVOLUTION_MS = 3_200L
    const val SCAN_SUCCESS_MS = 350L

    fun angle(base: Float, spinning: Boolean, elapsedMs: Long): Float {
        if (!spinning) return ((base % 360f) + 360f) % 360f
        val advanced = base + elapsedMs.coerceAtLeast(0L) * (360f / REVOLUTION_MS.toFloat())
        return ((advanced % 360f) + 360f) % 360f
    }
}

enum class PlaybackStartPlan {
    PLAY_ON_REMOTE,
    RECONNECT_THEN_PLAY,
    WAKE_SPOTIFY_AND_PLAY,
}

object SpotifyPlayPlanner {
    fun plan(isRemoteConnected: Boolean, hasAccessToken: Boolean): PlaybackStartPlan {
        if (isRemoteConnected) return PlaybackStartPlan.PLAY_ON_REMOTE
        if (hasAccessToken) return PlaybackStartPlan.RECONNECT_THEN_PLAY
        return PlaybackStartPlan.WAKE_SPOTIFY_AND_PLAY
    }
}
