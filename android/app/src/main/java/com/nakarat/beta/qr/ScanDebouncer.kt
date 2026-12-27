package com.nakarat.beta.qr

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class ScanDebouncer(
    private val windowMs: Long = 2_000L,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val locked = AtomicBoolean(false)
    private val lastValue = AtomicReference<String?>(null)
    private val lastAt = AtomicLong(0L)

    fun tryAcquire(raw: String): Boolean {
        val value = raw.trim()
        if (value.isEmpty()) return false
        val now = clock()
        val previous = lastValue.get()
        if (previous == value && now - lastAt.get() < windowMs) return false
        if (!locked.compareAndSet(false, true)) return false
        lastValue.set(value)
        lastAt.set(now)
        return true
    }

    fun release() {
        locked.set(false)
    }

    fun reset() {
        locked.set(false)
        lastValue.set(null)
        lastAt.set(0L)
    }
}
