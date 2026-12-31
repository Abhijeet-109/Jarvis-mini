package com.jarvis.assistant.diagnostics

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/**
 * Persists every Jarvis interaction as one timestamped JSONL line in app-private external storage:
 * `/sdcard/Android/data/com.jarvis.assistant/files/logs/jarvis_debug_log.jsonl`
 *
 * Easy to pull anytime via `adb pull` for diagnosing STT, routing, latency, and model replies.
 * Privacy guard: never call with PINs, passphrases, or contact phone numbers.
 */
class ConversationDebugLogger(context: Context) {
    private val logFile: File = File(
        context.applicationContext.getExternalFilesDir(null) ?: context.applicationContext.filesDir,
        "logs/jarvis_debug_log.jsonl",
    ).apply {
        parentFile?.mkdirs()
    }
    private val executor = Executors.newSingleThreadExecutor()
    private val tsFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS")

    val path: String
        get() = logFile.absolutePath

    fun logTurn(
        event: String,
        heard: String = "",
        route: String = "",
        tool: String = "",
        rawModel: String = "",
        reply: String = "",
        sttMs: Long = 0L,
        routeMs: Long = 0L,
        llmMs: Long = 0L,
        totalMs: Long = 0L,
        ok: Boolean = true,
        note: String = "",
    ) {
        val ts = LocalDateTime.now().format(tsFmt)
        val obj = JSONObject()
            .put("ts", ts)
            .put("event", event)
            .put("heard", heard)
            .put("route", route)
            .put("tool", tool)
            .put("raw_model", rawModel)
            .put("reply", reply)
            .put("stt_ms", sttMs)
            .put("route_ms", routeMs)
            .put("llm_ms", llmMs)
            .put("total_ms", totalMs)
            .put("ok", ok)
        if (note.isNotBlank()) obj.put("note", note)
        val line = obj.toString() + "\n"
        Log.d(TAG, line.trim())
        executor.execute {
            runCatching {
                rotateIfHuge()
                logFile.appendText(line)
            }
        }
    }

    private fun rotateIfHuge() {
        if (logFile.exists() && logFile.length() > MAX_BYTES) {
            val backup = File(logFile.parentFile, "jarvis_debug_log.prev.jsonl")
            runCatching {
                backup.delete()
                logFile.renameTo(backup)
            }
        }
    }

    private companion object {
        const val TAG = "JarvisDebugLog"
        const val MAX_BYTES = 5L * 1024L * 1024L // 5 MB cap
    }
}
