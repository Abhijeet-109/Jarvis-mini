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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class AlertStatus(val label: String) {
    UPCOMING("Upcoming"),
    FIRED("Fired"),
    MISSED("Missed"),
}

data class CustomReminder(
    val id: String,
    val title: String,
    val dueMillis: Long,
    val nextAlertMillis: Long,
    val alertCount: Int = 0,
    val enabled: Boolean = true,
    val status: AlertStatus = AlertStatus.UPCOMING,
    val snoozeMinutes: Int = 5,
    val tone: AlertTone = AlertTone.HARMONIC_BELL,
    val vibrate: Boolean = true,
    val cancelled: Boolean = false,
) {
    val isExhausted: Boolean get() = cancelled || !enabled || status != AlertStatus.UPCOMING || alertCount >= MAX_ALERTS

    companion object {
        const val MAX_ALERTS = 2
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
 * Persists all alerts (upcoming, fired, missed) in SharedPreferences, pre-caches
 * Cartesia audio via [AlertAudioCache] on create/edit for < 300 ms offline firing,
 * deletes unused audio on delete/edit, and caps ringing strictly at 2 alerts per reminder.
 */
class CustomReminderEngine(
    context: Context?,
    val audioCache: AlertAudioCache? = null,
    private val alarmScheduler: TaskReminderScheduler? = context?.let { TaskReminderScheduler(it) },
    private val onReminderDue: (reminder: CustomReminder, attemptNumber: Int) -> Unit,
) {
    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Any()
    private val reminders = mutableListOf<CustomReminder>()
    private var tickerJob: Job? = null

    private val _alertsFlow = MutableStateFlow<List<CustomReminder>>(emptyList())
    val alertsFlow: StateFlow<List<CustomReminder>> = _alertsFlow.asStateFlow()

    @Volatile
    var defaultTone: AlertTone = loadDefaultTone()
        private set

    @Volatile
    var defaultVibrate: Boolean = loadDefaultVibrate()
        private set

    @Volatile
    var activePromptReminder: CustomReminder? = null
        private set

    init {
        loadFromPrefs()
        markOverdueAsMissedOnBoot()
        rescheduleAllUpcomingAlarms()
        publishList()
        startTicker()
    }

    /**
     * Re-registers exact [android.app.AlarmManager] wakeups for all upcoming alerts.
     * Called on init, reboot (`BOOT_COMPLETED`), and app update (`MY_PACKAGE_REPLACED`).
     */
    fun rescheduleAllUpcomingAlarms() {
        val scheduler = alarmScheduler ?: return
        val upcoming = synchronized(lock) { reminders.filter { !it.isExhausted } }
        for (r in upcoming) {
            val attempt = (r.alertCount + 1).coerceIn(1, CustomReminder.MAX_ALERTS)
            scheduler.scheduleExactAlert(r.id, r.title, r.nextAlertMillis, attempt)
        }
        if (upcoming.isNotEmpty()) {
            Log.d(TAG, "Rescheduled ${upcoming.size} exact alarm(s)")
        }
    }

    /**
     * Invoked directly by [TaskReminderReceiver] when an exact [android.app.AlarmManager] alarm fires,
     * even if Always-listening is OFF or the device was in Doze.
     */
    fun handleExactAlarmFired(alertId: String, attemptNumber: Int) {
        val fired = synchronized(lock) {
            val idx = reminders.indexOfFirst { it.id == alertId }
            if (idx < 0) return
            val hit = reminders[idx]
            if (hit.isExhausted) return
            val updatedCount = maxOf(hit.alertCount + 1, attemptNumber).coerceAtMost(CustomReminder.MAX_ALERTS)
            val nextMs = System.currentTimeMillis() + hit.snoozeMinutes * 60_000L
            val updated = hit.copy(
                alertCount = updatedCount,
                nextAlertMillis = nextMs,
                status = if (updatedCount >= CustomReminder.MAX_ALERTS) AlertStatus.FIRED else AlertStatus.UPCOMING,
                enabled = updatedCount < CustomReminder.MAX_ALERTS,
            )
            reminders[idx] = updated
            saveToPrefs()
            updated to updatedCount
        }
        val (reminder, attempt) = fired
        if (attempt < CustomReminder.MAX_ALERTS && reminder.enabled) {
            alarmScheduler?.scheduleExactAlert(reminder.id, reminder.title, reminder.nextAlertMillis, attempt + 1)
        }
        activePromptReminder = reminder
        publishList()
        Log.d(TAG, "Exact AlarmManager fired attempt #$attempt/${CustomReminder.MAX_ALERTS} for '${reminder.title}'")
        onReminderDue(reminder, attempt)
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

    fun setDefaults(tone: AlertTone, vibrate: Boolean) {
        defaultTone = tone
        defaultVibrate = vibrate
        prefs?.edit()
            ?.putString(KEY_DEFAULT_TONE, tone.name)
            ?.putBoolean(KEY_DEFAULT_VIBRATE, vibrate)
            ?.apply()
    }

    fun addManualAlert(
        title: String,
        dueMillis: Long,
        snoozeMinutes: Int = 5,
        tone: AlertTone = defaultTone,
        vibrate: Boolean = defaultVibrate,
    ): CustomReminder {
        val cleaned = title.trim().ifBlank { "Reminder" }
        val id = "manual-${System.currentTimeMillis()}"
        val item = CustomReminder(
            id = id,
            title = cleaned,
            dueMillis = dueMillis,
            nextAlertMillis = dueMillis,
            alertCount = 0,
            enabled = true,
            status = AlertStatus.UPCOMING,
            snoozeMinutes = snoozeMinutes.coerceIn(1, 60),
            tone = tone,
            vibrate = vibrate,
        )
        synchronized(lock) {
            reminders.add(item)
            saveToPrefs()
        }
        alarmScheduler?.scheduleExactAlert(item.id, item.title, item.nextAlertMillis, attemptNumber = 1)
        audioCache?.preCacheBothStages(item.id, item.title)
        publishList()
        return item
    }

    fun updateAlert(
        id: String,
        newTitle: String,
        newDueMillis: Long,
        snoozeMinutes: Int,
        tone: AlertTone,
        vibrate: Boolean,
        enabled: Boolean,
    ) {
        val cleaned = newTitle.trim().ifBlank { "Reminder" }
        var changedTitle = false
        synchronized(lock) {
            val idx = reminders.indexOfFirst { it.id == id }
            if (idx < 0) return
            val old = reminders[idx]
            changedTitle = old.title != cleaned
            val nowMs = System.currentTimeMillis()
            val newStatus = if (enabled && newDueMillis >= nowMs - 30_000L) AlertStatus.UPCOMING else old.status
            reminders[idx] = old.copy(
                title = cleaned,
                dueMillis = newDueMillis,
                nextAlertMillis = newDueMillis,
                alertCount = if (newDueMillis >= nowMs - 30_000L) 0 else old.alertCount,
                snoozeMinutes = snoozeMinutes.coerceIn(1, 60),
                tone = tone,
                vibrate = vibrate,
                enabled = enabled,
                status = newStatus,
            )
            saveToPrefs()
        }
        if (changedTitle) {
            audioCache?.deleteForAlert(id)
            audioCache?.preCacheBothStages(id, cleaned)
        }
        publishList()
    }

    fun toggleAlertEnabled(id: String, enabled: Boolean) {
        synchronized(lock) {
            val idx = reminders.indexOfFirst { it.id == id }
            if (idx < 0) return
            val old = reminders[idx]
            val nowMs = System.currentTimeMillis()
            reminders[idx] = old.copy(
                enabled = enabled,
                status = if (enabled && old.dueMillis >= nowMs - 30_000L) AlertStatus.UPCOMING else old.status,
            )
            saveToPrefs()
        }
        publishList()
    }

    fun deleteAlert(id: String) {
        synchronized(lock) {
            reminders.removeAll { it.id == id }
            saveToPrefs()
        }
        alarmScheduler?.cancelExactAlert(id)
        audioCache?.deleteForAlert(id)
        publishList()
    }

    fun syncFromReply(reply: String, now: LocalDateTime = LocalDateTime.now()) {
        val zone = ZoneId.systemDefault()
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        val segments = TaskLineParser.parse(reply, now)
        val newlyAdded = mutableListOf<CustomReminder>()

        synchronized(lock) {
            for (seg in segments) {
                if (seg !is ReplySegment.TaskRow) continue
                val due = runCatching { LocalDateTime.parse(seg.rawDateTime, fmt) }.getOrNull() ?: continue
                val dueMs = due.atZone(zone).toInstant().toEpochMilli()
                if (dueMs < nowMs - 30_000L) continue
                val id = "${seg.title.lowercase(Locale.ROOT)}|${seg.rawDateTime}"
                if (reminders.none { it.id == id && !it.cancelled }) {
                    val created = CustomReminder(
                        id = id,
                        title = seg.title,
                        dueMillis = dueMs,
                        nextAlertMillis = dueMs,
                        alertCount = 0,
                        enabled = true,
                        status = AlertStatus.UPCOMING,
                        snoozeMinutes = 5,
                        tone = defaultTone,
                        vibrate = defaultVibrate,
                    )
                    reminders.add(created)
                    newlyAdded.add(created)
                }
            }
            if (newlyAdded.isNotEmpty()) {
                saveToPrefs()
                Log.d(TAG, "Queued ${newlyAdded.size} custom reminder(s)")
            }
        }
        for (item in newlyAdded) {
            alarmScheduler?.scheduleExactAlert(item.id, item.title, item.nextAlertMillis, attemptNumber = 1)
            audioCache?.preCacheBothStages(item.id, item.title)
        }
        if (newlyAdded.isNotEmpty()) {
            publishList()
        }
    }

    fun activeCount(): Int = synchronized(lock) { reminders.count { !it.isExhausted } }

    fun markActiveDone(): String? {
        val active = activePromptReminder ?: return null
        activePromptReminder = null
        synchronized(lock) {
            val idx = reminders.indexOfFirst { it.id == active.id }
            if (idx >= 0) {
                reminders[idx] = reminders[idx].copy(
                    status = AlertStatus.FIRED,
                    enabled = false,
                    alertCount = CustomReminder.MAX_ALERTS,
                )
            }
            saveToPrefs()
        }
        audioCache?.deleteForAlert(active.id)
        publishList()
        Log.d(TAG, "Reminder marked done: ${active.title}")
        return active.title
    }

    fun cancelActive(): String? {
        val active = activePromptReminder ?: return null
        activePromptReminder = null
        synchronized(lock) {
            reminders.removeAll { it.id == active.id }
            saveToPrefs()
        }
        audioCache?.deleteForAlert(active.id)
        publishList()
        Log.d(TAG, "Reminder cancelled: ${active.title}")
        return active.title
    }

    fun rescheduleActive(minutesFromNow: Long): String? {
        val active = activePromptReminder ?: return null
        activePromptReminder = null
        val nextMs = System.currentTimeMillis() + minutesFromNow * 60_000L
        synchronized(lock) {
            val idx = reminders.indexOfFirst { it.id == active.id }
            val updated = active.copy(
                dueMillis = nextMs,
                nextAlertMillis = nextMs,
                alertCount = 0,
                enabled = true,
                status = AlertStatus.UPCOMING,
                cancelled = false,
            )
            if (idx >= 0) {
                reminders[idx] = updated
            } else {
                reminders.add(updated)
            }
            saveToPrefs()
        }
        publishList()
        Log.d(TAG, "Reminder rescheduled in ${minutesFromNow}m: ${active.title}")
        return active.title
    }

    fun clearActivePrompt() {
        activePromptReminder = null
    }

    private fun markOverdueAsMissedOnBoot() {
        val cutoff = System.currentTimeMillis() - 10 * 60_000L
        var dirty = false
        synchronized(lock) {
            reminders.forEachIndexed { idx, r ->
                if (r.enabled && r.status == AlertStatus.UPCOMING && r.nextAlertMillis < cutoff) {
                    reminders[idx] = r.copy(status = AlertStatus.MISSED, enabled = false)
                    dirty = true
                }
            }
            if (dirty) saveToPrefs()
            audioCache?.pruneUnused(reminders.filter { it.status == AlertStatus.UPCOMING }.map { it.id }.toSet())
        }
    }

    private fun checkDueReminders(nowMs: Long) {
        val dueNow = synchronized(lock) {
            val hit = reminders.firstOrNull { !it.isExhausted && nowMs >= it.nextAlertMillis }
            if (hit != null) {
                val updatedCount = hit.alertCount + 1
                val updated = hit.copy(
                    alertCount = updatedCount,
                    nextAlertMillis = nowMs + hit.snoozeMinutes * 60_000L,
                    status = if (updatedCount >= CustomReminder.MAX_ALERTS) AlertStatus.FIRED else AlertStatus.UPCOMING,
                    enabled = updatedCount < CustomReminder.MAX_ALERTS,
                )
                val idx = reminders.indexOf(hit)
                if (idx >= 0) {
                    reminders[idx] = updated
                }
                saveToPrefs()
                updated to updatedCount
            } else {
                null
            }
        } ?: return

        val (reminder, attempt) = dueNow
        activePromptReminder = reminder
        publishList()
        Log.d(TAG, "Firing custom reminder attempt #$attempt/2 for '${reminder.title}'")
        onReminderDue(reminder, attempt)
    }

    private fun publishList() {
        val snapshot = synchronized(lock) {
            reminders.sortedWith(compareBy<CustomReminder> { it.status.ordinal }.thenBy { it.dueMillis })
        }
        _alertsFlow.value = snapshot
    }

    private fun saveToPrefs() {
        val p = prefs ?: return
        val arr = JSONArray()
        for (r in reminders) {
            if (r.cancelled) continue
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("title", r.title)
                    .put("dueMillis", r.dueMillis)
                    .put("nextAlertMillis", r.nextAlertMillis)
                    .put("alertCount", r.alertCount)
                    .put("enabled", r.enabled)
                    .put("status", r.status.name)
                    .put("snoozeMinutes", r.snoozeMinutes)
                    .put("tone", r.tone.name)
                    .put("vibrate", r.vibrate),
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
                    val tone = runCatching { AlertTone.valueOf(o.optString("tone")) }
                        .getOrDefault(AlertTone.HARMONIC_BELL)
                    val status = runCatching { AlertStatus.valueOf(o.optString("status")) }
                        .getOrDefault(AlertStatus.UPCOMING)
                    reminders.add(
                        CustomReminder(
                            id = o.getString("id"),
                            title = o.getString("title"),
                            dueMillis = o.getLong("dueMillis"),
                            nextAlertMillis = o.getLong("nextAlertMillis"),
                            alertCount = o.optInt("alertCount", 0),
                            enabled = o.optBoolean("enabled", true),
                            status = status,
                            snoozeMinutes = o.optInt("snoozeMinutes", 5).coerceIn(1, 60),
                            tone = tone,
                            vibrate = o.optBoolean("vibrate", true),
                        ),
                    )
                }
            }
        }
    }

    private fun loadDefaultTone(): AlertTone =
        runCatching {
            AlertTone.valueOf(prefs?.getString(KEY_DEFAULT_TONE, AlertTone.HARMONIC_BELL.name).orEmpty())
        }.getOrDefault(AlertTone.HARMONIC_BELL)

    private fun loadDefaultVibrate(): Boolean =
        prefs?.getBoolean(KEY_DEFAULT_VIBRATE, true) ?: true

    private companion object {
        const val TAG = "JarvisReminder"
        const val PREFS_NAME = "jarvis_custom_reminders"
        const val KEY_ITEMS = "items_json"
        const val KEY_DEFAULT_TONE = "default_tone"
        const val KEY_DEFAULT_VIBRATE = "default_vibrate"
        const val POLL_INTERVAL_MS = 5_000L
    }
}
