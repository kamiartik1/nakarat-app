package com.nakarat.beta.player

data class PlaybackTiming(
    /** First App Remote probe. A killed Spotify fails this and must be woken. */
    val connectProbeMs: Long = 1_600L,
    val connectRetryMs: Long = 3_000L,
    /** How long to keep reconnecting after waking Spotify before giving up. */
    val wakeReturnMs: Long = 20_000L,
    val confirmMs: Long = 2_200L,
    /** After a play callback error, keep waiting for a playing state before showing failure. */
    val failureWindowMs: Long = 9_000L,
    val pollMs: Long = 200L,
    /** App Remote play callback timeout. After this, confirm from player state. */
    val playCallbackTimeoutMs: Long = 4_000L,
    /** Ignore paused samples only inside this window after play. */
    val settleMs: Long = 1_500L,
    /** After a cold-wake connect, wait this long for the first player state before treating the socket as silent. */
    val stateReadyMs: Long = 1_500L,
) {
    companion object {
        val production = PlaybackTiming()

        val testing = PlaybackTiming(
            connectProbeMs = 800L,
            connectRetryMs = 400L,
            wakeReturnMs = 2_000L,
            confirmMs = 500L,
            failureWindowMs = 1_200L,
            pollMs = 20L,
            playCallbackTimeoutMs = 800L,
            settleMs = 400L,
            stateReadyMs = 300L,
        )
    }
}
