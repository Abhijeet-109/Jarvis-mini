package com.jarvis.assistant.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.voice.wakeword.WakeWordPreferences

/**
 * Posts a "Tap to resume" notification after device reboot when always-listening was enabled.
 *
 * Strictly complies with Android 14+ rules: NEVER attempts to start a microphone
 * foreground service from a background BOOT_COMPLETED broadcast.
 */
class JarvisBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = WakeWordPreferences(context)
        if (prefs.loadAlwaysListening()) {
            JarvisNotificationHelper.showTapToResumeNotification(
                context = context,
                reason = "Your phone restarted. Tap to resume listening for \"Jarvis\".",
            )
        }
    }
}
