package com.jarvis.assistant.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.voice.wakeword.WakeWordPreferences

/**
 * Posts a "Tap to resume" notification after device reboot or app update when
 * always-listening was enabled. Never starts a microphone FGS from background.
 */
class JarvisBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        // Re-register exact AlarmManager wakeups for every upcoming alert after reboot or update.
        val app = context.applicationContext as? com.jarvis.assistant.JarvisApp
        app?.appContainer?.customReminderEngine?.rescheduleAllUpcomingAlarms()
        val prefs = WakeWordPreferences(context)
        if (prefs.loadAlwaysListening()) {
            val reason = if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                "J.A.R.V.I.S updated. Tap to resume listening and custom alerts."
            } else {
                "Your phone restarted. Tap to resume listening for \"Jarvis\"."
            }
            JarvisNotificationHelper.showTapToResumeNotification(
                context = context,
                reason = reason,
            )
        }
    }
}
