package com.jarvis.assistant.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.jarvis.assistant.JarvisApp
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.service.JarvisNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives scheduled 15-minute heads-up and due-time check-in task reminders.
 * Plays a modern harmonic chime, posts an actionable high-priority notification,
 * and speaks the reminder aloud in Jarvis's real Cartesia voice.
 */
class TaskReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "your task" }
        val requestCode = intent.getIntExtra(EXTRA_REQUEST_CODE, 2001)
        val app = context.applicationContext as? JarvisApp ?: return
        val coordinator = app.appContainer.voiceCoordinator

        when (intent.action) {
            ACTION_CUSTOM_ALERT -> {
                val alertId = intent.getStringExtra(EXTRA_ALERT_ID).orEmpty()
                val attempt = intent.getIntExtra(EXTRA_ATTEMPT, 1)
                Log.d(TAG, "Exact AlarmManager woke receiver id=$alertId attempt=$attempt")
                if (alertId.isNotBlank()) {
                    app.appContainer.customReminderEngine?.handleExactAlarmFired(alertId, attempt)
                }
            }
            ACTION_MARK_DONE -> {
                NotificationManagerCompat.from(context).cancel(requestCode)
                Log.d(TAG, "Action MARK_DONE for '$title'")
                coordinator.onTextCommandSubmitted("Mark \"$title\" as done")
            }
            ACTION_SNOOZE_15 -> {
                NotificationManagerCompat.from(context).cancel(requestCode)
                TaskReminderScheduler(context).scheduleSnooze(title, minutesFromNow = 15L)
                Log.d(TAG, "Action SNOOZE_15 for '$title'")
            }
            ACTION_CANCEL -> {
                NotificationManagerCompat.from(context).cancel(requestCode)
                TaskReminderScheduler(context).cancel(requestCode)
                Log.d(TAG, "Action CANCEL for '$title'")
            }
            ACTION_HEADS_UP -> {
                val spoken = "Quick reminder, sir. $title is due in 15 minutes."
                showReminderNotification(
                    context = context,
                    requestCode = requestCode,
                    heading = "Upcoming · 15 min",
                    body = title,
                    isDueCheckIn = false,
                )
                val pending = goAsync()
                scope.launch {
                    try {
                        TaskReminderChimePlayer.play(urgent = false)
                        coordinator.speakReminderAlert(spoken, openFollowUp = false)
                    } finally {
                        pending.finish()
                    }
                }
            }
            ACTION_DUE_CHECK -> {
                val spoken = "It's time for $title, sir. Did you complete this task?"
                showReminderNotification(
                    context = context,
                    requestCode = requestCode,
                    heading = "Task Check-in",
                    body = "Did you complete \"$title\"?",
                    isDueCheckIn = true,
                )
                val pending = goAsync()
                scope.launch {
                    try {
                        TaskReminderChimePlayer.play(urgent = true)
                        coordinator.speakReminderAlert(spoken, openFollowUp = true)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    private fun showReminderNotification(
        context: Context,
        requestCode: Int,
        heading: String,
        body: String,
        isDueCheckIn: Boolean,
    ) {
        if (!JarvisNotificationHelper.canPostNotifications(context)) return
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            requestCode,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(heading)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openPending)

        if (isDueCheckIn) {
            builder.addAction(0, "Yes (Done)", actionIntent(context, requestCode, ACTION_MARK_DONE, body.substringAfter("\"").substringBefore("\""), 1))
            builder.addAction(0, "No (+15m)", actionIntent(context, requestCode, ACTION_SNOOZE_15, body.substringAfter("\"").substringBefore("\""), 2))
            builder.addAction(0, "Cancel", actionIntent(context, requestCode, ACTION_CANCEL, body.substringAfter("\"").substringBefore("\""), 3))
        } else {
            builder.addAction(0, "Snooze 15m", actionIntent(context, requestCode, ACTION_SNOOZE_15, body, 4))
            builder.addAction(0, "Dismiss", actionIntent(context, requestCode, ACTION_CANCEL, body, 5))
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(requestCode, builder.build())
        }
    }

    private fun actionIntent(
        context: Context,
        requestCode: Int,
        action: String,
        title: String,
        offset: Int,
    ): PendingIntent {
        val intent = Intent(context, TaskReminderReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_REQUEST_CODE, requestCode)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode + offset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_REMINDERS,
            "Jarvis Task Reminders",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "15-minute heads-up and due-time voice check-ins for scheduled tasks."
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "JarvisReminder"
        const val CHANNEL_REMINDERS = "jarvis_reminders"
        const val ACTION_CUSTOM_ALERT = "com.jarvis.assistant.reminder.CUSTOM_ALERT"
        const val ACTION_HEADS_UP = "com.jarvis.assistant.reminder.HEADS_UP"
        const val ACTION_DUE_CHECK = "com.jarvis.assistant.reminder.DUE_CHECK"
        const val ACTION_MARK_DONE = "com.jarvis.assistant.reminder.MARK_DONE"
        const val ACTION_SNOOZE_15 = "com.jarvis.assistant.reminder.SNOOZE_15"
        const val ACTION_CANCEL = "com.jarvis.assistant.reminder.CANCEL"
        const val EXTRA_ALERT_ID = "extra_alert_id"
        const val EXTRA_ATTEMPT = "extra_attempt"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_REQUEST_CODE = "extra_request_code"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
