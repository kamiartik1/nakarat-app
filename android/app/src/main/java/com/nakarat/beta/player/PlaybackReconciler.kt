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
        return if (value.matches(Regex("^[A-Za-z0-9]{22}$"))) value else null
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
     * Playback counts as started when Spotify is not paused and the current track is the
     * scanned URI, or the first new track that started after our play call (a relink).
     * A later skip or autoplay URI is not accepted. The previous track still playing is not success.
     */
    fun playbackStarted(
        requestedURI: String,
        observation: PlaybackObservation?,
        trackURIBeforePlay: String?,
        acceptedRelinkURI: String? = null,
    ): Boolean {
        if (observation == null || observation.isPaused) return false
        if (confirm(requestedURI, observation) == PlaybackConfirmation.REQUESTED_TRACK_PLAYING) return true
        val observed = observation.trackURI.trim()
        if (observed.isEmpty()) return false
        val accepted = acceptedRelinkURI?.trim().orEmpty()
        if (accepted.isNotEmpty()) {
            return trackID(observed) == trackID(accepted) || observed == accepted
        }
        val before = trackURIBeforePlay?.trim().orEmpty()
        if (before.isEmpty()) return true
        return observed != before && trackID(observed) != trackID(before)
    }

    fun isAcceptedTrack(
        requestedURI: String,
        observation: PlaybackObservation,
        trackURIBeforePlay: String?,
        acceptedRelinkURI: String?,
        alreadyConfirmed: Boolean,
    ): Boolean {
        val confirmation = confirm(requestedURI, observation)
        if (confirmation == PlaybackConfirmation.REQUESTED_TRACK_PLAYING ||
            confirmation == PlaybackConfirmation.REQUESTED_TRACK_PAUSED
        ) {
            return true
        }
        val observed = observation.trackURI.trim()
        val accepted = acceptedRelinkURI?.trim().orEmpty()
        if (accepted.isNotEmpty()) {
            return trackID(observed) == trackID(accepted) || observed == accepted
        }
        if (alreadyConfirmed || observed.isEmpty()) return false
        val before = trackURIBeforePlay?.trim().orEmpty()
        if (before.isEmpty()) return true
        return observed != before && trackID(observed) != trackID(before)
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
