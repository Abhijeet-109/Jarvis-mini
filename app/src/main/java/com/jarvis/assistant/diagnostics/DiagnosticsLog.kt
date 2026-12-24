package com.jarvis.assistant.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DiagnosticCommandEntry(
    val timestampMs: Long,
    val intent: String,
    val confidence: Float,
    val route: String,
    val latencyMs: Long,
)

/**
 * In-memory ring buffer storing the last 20 command routing records for the Diagnostics screen.
 * PRIVACY RULE: stores NO raw utterances, contact names, phone numbers, or addresses.
 */
object DiagnosticsLog {
    private const val MAX_ENTRIES = 20
    private val _entries = MutableStateFlow<List<DiagnosticCommandEntry>>(emptyList())
    val entries: StateFlow<List<DiagnosticCommandEntry>> = _entries.asStateFlow()

    fun record(intent: String, confidence: Float, route: String, latencyMs: Long) {
        val item = DiagnosticCommandEntry(
            timestampMs = System.currentTimeMillis(),
            intent = intent,
            confidence = confidence,
            route = route,
            latencyMs = latencyMs,
        )
        val updated = (listOf(item) + _entries.value).take(MAX_ENTRIES)
        _entries.value = updated
    }

    fun clear() {
        _entries.value = emptyList()
    }
}
