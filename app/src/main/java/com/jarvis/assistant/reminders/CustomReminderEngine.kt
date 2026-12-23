package com.jarvis.assistant.reminders

import android.content.Context
import android.util.Log
import com.jarvis.assistant.core.model.ReplySegment
import com.jarvis.assistant.core.model.TaskLineParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CustomReminder(
    val id: String,
    val title: String,
    val dueMillis: Long,
    val nextAlertMillis: Long,
    val alertCount: Int = 0,
    val cancelled: Boolean = false,
) {
    val isExhausted: Boolean get() = cancelled || alertCount >= MAX_ALERTS

    companion object {
        const val MAX_ALERTS = 2
        const val FOLLOW_UP_GAP_MS = 5 * 60_000L
    }
}

sealed interface ReminderVoiceAction {
    data class MarkDone(val title: String) : ReminderVoiceAction
    data class Cancel(val title: String) : ReminderVoiceAction
    data class Reschedule(val title: String, val minutesFromNow: Long) : ReminderVoiceAction
}

/**
 * Pure-Kotlin parser for natural voice replies to an active reminder check-in.
 */
object ReminderVoiceCommandParser {

    private val minutesRegex = Regex("""(\d+)\s*(?:min|mins|minute|minutes)\b""", RegexOption.IGNORE_CASE)
    private val hoursRegex = Regex("""(\d+)\s*(?:hr|hrs|hour|hours)\b""", RegexOption.IGNORE_CASE)

    fun parse(utterance: String, activeTitle: String): ReminderVoiceAction? {
        val lower = utterance
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\w\s']"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (lower.isEmpty()) return null

        // Mark as done / complete
        if (lower.contains("mark as done") ||
            lower.contains("done jarvis") ||
            lower == "done" ||
            lower.contains("completed") ||
            lower == "yes" ||
            lower.startsWith("yes ") ||
            lower.contains("finished")
        ) {
            return ReminderVoiceAction.MarkDone(activeTitle)
        }

        // Reschedule ("reschedule it jarvis in 10 minutes", "remind me in 2 hours")
        if (lower.contains("reschedule") || lower.contains("snooze") || lower.contains("later") || lower.contains("remind me")) {
            val mins = minutesRegex.find(lower)?.groupValues?.get(1)?.toLongOrNull()
            val hrs = hoursRegex.find(lower)?.groupValues?.get(1)?.toLongOrNull()
            val totalMins = when {
                mins != null && mins > 0 -> mins
                hrs != null && hrs > 0 -> hrs * 60L
                else -> 15L
            }
            return ReminderVoiceAction.Reschedule(activeTitle, totalMins)
        }

        // Cancel / dismiss
        if (lower.contains("cancel it") ||
            lower == "cancel" ||
            lower.contains("dismiss") ||
            lower.contains("stop reminding") ||
            lower == "no"
        ) {
            return ReminderVoiceAction.Cancel(activeTitle)
        }

        return null
    }
}

/**
 * Custom in-app reminder alert engine (does NOT use Android AlarmManager).
 *
 * Persists scheduled tasks in SharedPreferences, polls every 5 seconds inside the
 * app/foreground-service process, plays a crisp 1.5 s beep/chime, speaks
 * "Reminder sir, please <title>.", opens listening mode for natural voice reply,
 * and stops strictly after 2 alerts per reminder.
 */
class CustomReminderEngine(
    context: Context?,
    private val onReminderDue: (reminder: CustomReminder, attemptNumber: Int) -> Unit,
) {
    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Any()
    private val reminders = mutableListOf<CustomReminder>()
    private var tickerJob: Job? = null

    @Volatile
    var activePromptReminder: CustomReminder? = null
        private set

    init {
        loadFromPrefs()
        startTicker()
    }

    fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                checkDueReminders(System.currentTimeMillis())
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    fun stop() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun syncFromReply(reply: String, now: LocalDateTime = LocalDateTime.now()) {
        val zone = ZoneId.systemDefault()
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        val segments = TaskLineParser.parse(reply, now)
        var added = 0

        synchronized(lock) {
            for (seg in segments) {
                if (seg !is ReplySegment.TaskRow) continue
                val due = runCatching { LocalDateTime.parse(seg.rawDateTime, fmt) }.getOrNull() ?: continue
                val dueMs = due.atZone(zone).toInstant().toEpochMilli()
                // Only schedule future tasks (or tasks due within the last 30s).
                if (dueMs < nowMs - 30_000L) continue
                val id = "${seg.title.lowercase(Locale.ROOT)}|${seg.rawDateTime}"
                if (reminders.none { it.id == id && !it.cancelled }) {
                    reminders.add(
                        CustomReminder(
                            id = id,
                            title = seg.title,
                            dueMillis = dueMs,
                            nextAlertMillis = dueMs,
                            alertCount = 0,
                        ),
                    )
                    added++
                }
            }
            if (added > 0) {
                saveToPrefs()
                Log.d(TAG, "Queued $added custom reminder(s); active=${reminders.count { !it.isExhausted }}")
            }
        }
    }

    fun activeCount(): Int = synchronized(lock) { reminders.count { !it.isExhausted } }

    fun markActiveDone(): String? {
        val active = activePromptReminder ?: return null
        activePromptReminder = null
        synchronized(lock) {
            reminders.removeAll { it.id == active.id || it.title.equals(active.title, ignoreCase = true) }
            saveToPrefs()
        }
        Log.d(TAG, "Reminder marked done: ${active.title}")
        return active.title
    }

    fun cancelActive(): String? {
        val active = activePromptReminder ?: return null
        activePromptReminder = null
        synchronized(lock) {
            reminders.removeAll { it.id == active.id || it.title.equals(active.title, ignoreCase = true) }
            saveToPrefs()
        }
        Log.d(TAG, "Reminder cancelled: ${active.title}")
        return active.title
    }

    fun rescheduleActive(minutesFromNow: Long): String? {
        val active = activePromptReminder ?: return null
        activePromptReminder = null
        val nextMs = System.currentTimeMillis() + minutesFromNow * 60_000L
        synchronized(lock) {
            reminders.removeAll { it.id == active.id }
            reminders.add(
                active.copy(
                    id = "${active.title.lowercase(Locale.ROOT)}|resched-$nextMs",
                    dueMillis = nextMs,
                    nextAlertMillis = nextMs,
                    alertCount = 0,
                    cancelled = false,
                ),
            )
            saveToPrefs()
        }
        Log.d(TAG, "Reminder rescheduled in ${minutesFromNow}m: ${active.title}")
        return active.title
    }

    fun clearActivePrompt() {
        activePromptReminder = null
    }

    private fun checkDueReminders(nowMs: Long) {
        val dueNow = synchronized(lock) {
            val hit = reminders.firstOrNull { !it.isExhausted && nowMs >= it.nextAlertMillis }
            if (hit != null) {
                val updatedCount = hit.alertCount + 1
                val updated = hit.copy(
                    alertCount = updatedCount,
                    nextAlertMillis = nowMs + CustomReminder.FOLLOW_UP_GAP_MS,
                )
                val idx = reminders.indexOf(hit)
                if (idx >= 0) {
                    if (updatedCount >= CustomReminder.MAX_ALERTS) {
                        reminders.removeAt(idx)
                    } else {
                        reminders[idx] = updated
                    }
                }
                saveToPrefs()
                updated to updatedCount
            } else {
                null
            }
        } ?: return

        val (reminder, attempt) = dueNow
        activePromptReminder = reminder
        Log.d(TAG, "Firing custom reminder attempt #$attempt/2 for '${reminder.title}'")
        onReminderDue(reminder, attempt)
    }

    private fun saveToPrefs() {
        val p = prefs ?: return
        val arr = JSONArray()
        for (r in reminders) {
            if (r.isExhausted) continue
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("title", r.title)
                    .put("dueMillis", r.dueMillis)
                    .put("nextAlertMillis", r.nextAlertMillis)
                    .put("alertCount", r.alertCount),
            )
        }
        p.edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    private fun loadFromPrefs() {
        val raw = prefs?.getString(KEY_ITEMS, null) ?: return
        runCatching {
            val arr = JSONArray(raw)
            synchronized(lock) {
                reminders.clear()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    reminders.add(
                        CustomReminder(
                            id = o.getString("id"),
                            title = o.getString("title"),
                            dueMillis = o.getLong("dueMillis"),
                            nextAlertMillis = o.getLong("nextAlertMillis"),
                            alertCount = o.optInt("alertCount", 0),
                        ),
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "JarvisReminder"
        const val PREFS_NAME = "jarvis_custom_reminders"
        const val KEY_ITEMS = "items_json"
        const val POLL_INTERVAL_MS = 5_000L
    }
}
