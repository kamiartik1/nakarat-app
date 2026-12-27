package com.nakarat.beta.player

/** Observed Spotify transport. The URI is used only to confirm the scanned card. */
data class PlaybackObservation(
    val trackURI: String,
    val isPaused: Boolean,
    val positionMs: Int,
    val durationMs: Int,
)

enum class PlaybackConfirmation {
    REQUESTED_TRACK_PLAYING,
    REQUESTED_TRACK_PAUSED,
    DIFFERENT_TRACK,
    UNKNOWN,
}

enum class PlaybackAttemptDecision {
    SUCCEEDED,
    RETRY,
    FAILED,
}

object PlaybackReconciler {
    const val MAX_ATTEMPTS = 3

    fun trackID(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val value = raw.trim()
        val marker = "spotify:track:"
        val index = value.indexOf(marker)
        if (index >= 0) {
            val id = value.substring(index + marker.length).substringBefore('?')
            return id.ifBlank { null }
        }
        return if (value.matches(Regex("^[A-Za-z0-9]{16,32}$"))) value else null
    }

    fun confirm(requestedURI: String, observation: PlaybackObservation?): PlaybackConfirmation {
        val requested = trackID(requestedURI) ?: return PlaybackConfirmation.UNKNOWN
        val observed = trackID(observation?.trackURI) ?: return PlaybackConfirmation.UNKNOWN
        if (requested != observed) return PlaybackConfirmation.DIFFERENT_TRACK
        return if (observation?.isPaused == true) {
            PlaybackConfirmation.REQUESTED_TRACK_PAUSED
        } else {
            PlaybackConfirmation.REQUESTED_TRACK_PLAYING
        }
    }

    /**
     * A play callback error is not a failure when Spotify is already playing the scanned track.
     * App Remote can report a dropped connection after playback has started.
     */
    fun decide(
        confirmation: PlaybackConfirmation,
        callbackFailed: Boolean,
        attempt: Int,
        maxAttempts: Int = MAX_ATTEMPTS,
    ): PlaybackAttemptDecision {
        if (confirmation == PlaybackConfirmation.REQUESTED_TRACK_PLAYING) {
            return PlaybackAttemptDecision.SUCCEEDED
        }
        if (attempt < maxAttempts) {
            return PlaybackAttemptDecision.RETRY
        }
        if (!callbackFailed && confirmation != PlaybackConfirmation.DIFFERENT_TRACK) {
            return PlaybackAttemptDecision.SUCCEEDED
        }
        return PlaybackAttemptDecision.FAILED
    }

    fun shouldShowPlaybackError(decision: PlaybackAttemptDecision): Boolean =
        decision == PlaybackAttemptDecision.FAILED
}
