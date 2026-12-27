package com.nakarat.beta.qr

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanDebouncerTest {
    @Test
    fun holdingSameCardFiresOnceUntilReleased() {
        var now = 1_000L
        val debouncer = ScanDebouncer(windowMs = 2_000L, clock = { now })
        assertTrue(debouncer.tryAcquire("spotify:track:4cOdK2wGLETKBW3PvgPWqT"))
        assertFalse(debouncer.tryAcquire("spotify:track:4cOdK2wGLETKBW3PvgPWqT"))
        debouncer.release()
        assertFalse(debouncer.tryAcquire("spotify:track:4cOdK2wGLETKBW3PvgPWqT"))
        now += 2_500L
        assertTrue(debouncer.tryAcquire("spotify:track:4cOdK2wGLETKBW3PvgPWqT"))
    }
}
