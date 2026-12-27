package com.nakarat.beta.player

data class PlaybackTiming(
    /** First App Remote probe. A killed Spotify fails this and must be woken. */
    val connectProbeMs: Long = 1_600L,
    val connectRetryMs: Long = 3_000L,
    /** How long to keep reconnecting after waking Spotify before giving up. */
    val wakeReturnMs: Long = 20_000L,
    val confirmMs: Long = 2_200L,
    val pollMs: Long = 200L,
) {
    companion object {
        val production = PlaybackTiming()

        val testing = PlaybackTiming(
            connectProbeMs = 800L,
            connectRetryMs = 400L,
            wakeReturnMs = 2_000L,
            confirmMs = 500L,
            pollMs = 20L,
        )
    }
}
