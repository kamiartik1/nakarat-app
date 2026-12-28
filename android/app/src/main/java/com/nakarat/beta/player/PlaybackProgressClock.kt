package com.nakarat.beta.player

/**
 * Local progress between Spotify player-state updates.
 * Each player-state sample resyncs the anchor; ticks advance from that sample.
 */
class PlaybackProgressClock(
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private var anchorPositionMs: Int = 0
    private var anchorAtMs: Long = 0L
    private var durationMs: Int = 0
    private var playing: Boolean = false

    fun reset() {
        anchorPositionMs = 0
        anchorAtMs = 0L
        durationMs = 0
        playing = false
    }

    fun resync(
        positionMs: Int,
        durationMs: Int,
        playing: Boolean,
        nowMs: Long = this.nowMs(),
    ) {
        this.anchorPositionMs = positionMs.coerceAtLeast(0)
        this.anchorAtMs = nowMs
        this.durationMs = durationMs.coerceAtLeast(0)
        this.playing = playing
    }

    fun position(nowMs: Long = this.nowMs()): Int {
        val raw = if (!playing) {
            anchorPositionMs
        } else {
            val elapsed = (nowMs - anchorAtMs).toInt().coerceAtLeast(0)
            anchorPositionMs + elapsed
        }
        return if (durationMs > 0) raw.coerceAtMost(durationMs) else raw
    }

    fun snapshot(nowMs: Long = this.nowMs()): HiddenPlaybackSnapshot =
        HiddenPlaybackSnapshot(
            isPlaying = playing,
            progressMs = position(nowMs),
            durationMs = durationMs,
        )
}
