package com.jarvis.assistant.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.jarvis.assistant.core.model.ReplySegment
import com.jarvis.assistant.core.model.TaskLineParser
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs

enum class ReminderKind {
    HEADS_UP_15_MIN,
    DUE_CHECK_IN,
}

data class ScheduledReminderPlan(
    val title: String,
    val dueDateTime: LocalDateTime,
    val triggerAtMillis: Long,
    val kind: ReminderKind,
    val requestCode: Int,
)

/**
 * Pure-Kotlin planning helper for 15-minute heads-up and due-time task reminders.
 */
object TaskReminderPlanner {
    const val HEADS_UP_MINUTES = 15L

    fun computePlans(
        rawReply: String,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<ScheduledReminderPlan> {
        val segments = TaskLineParser.parse(rawReply, now)
        val plans = mutableListOf<ScheduledReminderPlan>()

        for (seg in segments) {
            if (seg !is ReplySegment.TaskRow) continue
            val due = runCatching {
                LocalDateTime.parse(
                    seg.rawDateTime,
                    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
                )
            }.getOrNull() ?: continue

            val dueMillis = due.atZone(zoneId).toInstant().toEpochMilli()
            val headsUp = due.minusMinutes(HEADS_UP_MINUTES)
            val headsUpMillis = headsUp.atZone(zoneId).toInstant().toEpochMilli()
            val nowMillis = now.atZone(zoneId).toInstant().toEpochMilli()

            if (headsUpMillis > nowMillis + 5_000L) {
                plans.add(
                    ScheduledReminderPlan(
                        title = seg.title,
                        dueDateTime = due,
                        triggerAtMillis = headsUpMillis,
                        kind = ReminderKind.HEADS_UP_15_MIN,
                        requestCode = stableCode(seg.title, seg.rawDateTime, ReminderKind.HEADS_UP_15_MIN),
                    ),
                )
            }
            if (dueMillis > nowMillis + 5_000L) {
                plans.add(
                    ScheduledReminderPlan(
                        title = seg.title,
                        dueDateTime = due,
                        triggerAtMillis = dueMillis,
                        kind = ReminderKind.DUE_CHECK_IN,
                        requestCode = stableCode(seg.title, seg.rawDateTime, ReminderKind.DUE_CHECK_IN),
                    ),
                )
            }
        }
        return plans
    }

    fun stableCode(title: String, rawDateTime: String, kind: ReminderKind): Int {
        val raw = "${title.lowercase().trim()}|$rawDateTime|${kind.name}".hashCode()
        return abs(raw and 0x7FFFFFFF) % 900_000 + 10_000
    }
}

/**
 * Schedules local Android [AlarmManager] alerts (15-min heads-up + due-time check-in)
 * directly from parsed task lines without wasting extra n8n polling calls.
 */
class TaskReminderScheduler(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun syncFromReply(reply: String) {
        val plans = TaskReminderPlanner.computePlans(reply)
        for (plan in plans) {
            schedulePlan(plan)
        }
        if (plans.isNotEmpty()) {
            Log.d(TAG, "Scheduled ${plans.size} reminder alarm(s)")
        }
    }

    fun scheduleSnooze(title: String, minutesFromNow: Long = 15L) {
        val triggerAt = System.currentTimeMillis() + minutesFromNow * 60_000L
        val code = TaskReminderPlanner.stableCode(title, "snooze-$triggerAt", ReminderKind.DUE_CHECK_IN)
        scheduleExactOrFallback(
            requestCode = code,
            triggerAtMillis = triggerAt,
            title = title,
            kind = ReminderKind.DUE_CHECK_IN,
        )
        Log.d(TAG, "Snoozed '$title' by $minutesFromNow min")
    }

    fun cancel(requestCode: Int) {
        val intent = Intent(appContext, TaskReminderReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching { alarmManager.cancel(pending) }
    }

    /**
     * Schedules an exact [AlarmManager] wakeup for a single [CustomReminder] alert ID.
     * Fires even in Doze and when Always-listening is OFF.
     */
    fun scheduleExactAlert(alertId: String, title: String, triggerAtMillis: Long, attemptNumber: Int) {
        if (triggerAtMillis <= System.currentTimeMillis() - 5_000L) return
        val code = TaskReminderPlanner.stableCode(alertId, "attempt-$attemptNumber", ReminderKind.DUE_CHECK_IN)
        val intent = Intent(appContext, TaskReminderReceiver::class.java).apply {
            action = TaskReminderReceiver.ACTION_CUSTOM_ALERT
            putExtra(TaskReminderReceiver.EXTRA_ALERT_ID, alertId)
            putExtra(TaskReminderReceiver.EXTRA_TITLE, title)
            putExtra(TaskReminderReceiver.EXTRA_ATTEMPT, attemptNumber)
            putExtra(TaskReminderReceiver.EXTRA_REQUEST_CODE, code)
        }
        val pending = PendingIntent.getBroadcast(
            appContext,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
                Log.d(TAG, "Scheduled exact AlarmManager wakeup id=$alertId attempt=$attemptNumber at=$triggerAtMillis")
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
                Log.w(TAG, "Exact alarm permission denied; using setAndAllowWhileIdle for id=$alertId")
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to schedule alert alarm: ${err.message}")
        }
    }

    fun cancelExactAlert(alertId: String) {
        for (attempt in 1..CustomReminder.MAX_ALERTS) {
            val code = TaskReminderPlanner.stableCode(alertId, "attempt-$attempt", ReminderKind.DUE_CHECK_IN)
            cancel(code)
        }
    }

    fun canScheduleExact(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

    private fun schedulePlan(plan: ScheduledReminderPlan) {
        scheduleExactOrFallback(
            requestCode = plan.requestCode,
            triggerAtMillis = plan.triggerAtMillis,
            title = plan.title,
            kind = plan.kind,
        )
    }

    private fun scheduleExactOrFallback(
        requestCode: Int,
        triggerAtMillis: Long,
        title: String,
        kind: ReminderKind,
    ) {
        val intent = Intent(appContext, TaskReminderReceiver::class.java).apply {
            action = if (kind == ReminderKind.HEADS_UP_15_MIN) {
                TaskReminderReceiver.ACTION_HEADS_UP
            } else {
                TaskReminderReceiver.ACTION_DUE_CHECK
            }
            putExtra(TaskReminderReceiver.EXTRA_TITLE, title)
            putExtra(TaskReminderReceiver.EXTRA_REQUEST_CODE, requestCode)
        }
        val pending = PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to schedule alarm: ${err.message}")
        }
    }

    private companion object {
        const val TAG = "JarvisReminder"
    }
}
