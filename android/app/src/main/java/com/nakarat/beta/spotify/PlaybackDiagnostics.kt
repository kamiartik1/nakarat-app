package com.nakarat.beta.spotify

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ring buffer of App Remote events for the hidden diagnostics overlay. */
object PlaybackDiagnostics {
    const val CAPACITY = 40

    private val formatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    @Synchronized
    fun record(message: String) {
        val line = "${formatter.format(Date())}  $message"
        val next = (_lines.value + line).takeLast(CAPACITY)
        _lines.value = next
    }

    fun text(): String = _lines.value.joinToString("\n")
}
