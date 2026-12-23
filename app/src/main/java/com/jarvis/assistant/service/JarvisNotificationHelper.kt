package com.jarvis.assistant.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R

/**
 * Builds the persistent foreground notification (Pause/Resume + Stop) and the
 * post-reboot / post-kill "Tap to resume" notification.
 */
object JarvisNotificationHelper {

    const val CHANNEL_LISTENING = "jarvis_listening"
    const val CHANNEL_RESUME = "jarvis_resume"

    const val NOTIFICATION_ID_FOREGROUND = 1001
    const val NOTIFICATION_ID_RESUME = 1002

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val listeningChannel = NotificationChannel(
            CHANNEL_LISTENING,
            "Jarvis Always-Listening",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Shows when Jarvis is listening for the wake word in the background."
            setShowBadge(false)
        }

        val resumeChannel = NotificationChannel(
            CHANNEL_RESUME,
            "Jarvis Resume Reminder",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Reminds you to resume Jarvis after a reboot or system interruption."
        }

        manager.createNotificationChannel(listeningChannel)
        manager.createNotificationChannel(resumeChannel)
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun buildForegroundNotification(
        context: Context,
        statusText: String,
        isPaused: Boolean,
    ): Notification {
        ensureChannels(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleAction = if (isPaused) {
            val resumeIntent = Intent(context, JarvisListeningService::class.java).apply {
                action = JarvisListeningService.ACTION_RESUME
            }
            val resumePending = PendingIntent.getService(
                context,
                1,
                resumeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            NotificationCompat.Action.Builder(0, "Resume", resumePending).build()
        } else {
            val pauseIntent = Intent(context, JarvisListeningService::class.java).apply {
                action = JarvisListeningService.ACTION_PAUSE
            }
            val pausePending = PendingIntent.getService(
                context,
                2,
                pauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            NotificationCompat.Action.Builder(0, "Pause", pausePending).build()
        }

        val stopIntent = Intent(context, JarvisListeningService::class.java).apply {
            action = JarvisListeningService.ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            context,
            3,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopAction = NotificationCompat.Action.Builder(0, "Stop", stopPending).build()

        return NotificationCompat.Builder(context, CHANNEL_LISTENING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("J.A.R.V.I.S")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPending)
            .addAction(toggleAction)
            .addAction(stopAction)
            .build()
    }

    fun showTapToResumeNotification(context: Context, reason: String) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val resumeAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_RESUME_LISTENING, true)
        }
        val pending = PendingIntent.getActivity(
            context,
            10,
            resumeAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_RESUME)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Tap to resume Jarvis")
            .setContentText(reason)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_RESUME, notification)
        }
    }

    fun clearResumeNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_RESUME)
        }
    }

    const val EXTRA_RESUME_LISTENING = "extra_resume_listening"
}
