package com.jarvis.assistant.calls

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.jarvis.assistant.reminders.AlertTone
import com.jarvis.assistant.reminders.TaskReminderChimePlayer
import com.jarvis.assistant.tools.PhoneToolResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Executes native utility actions locally (system alarm, timer, maps navigation,
 * find-my-phone chime, and confirmed TelecomManager calls).
 */
class UtilityActionExecutor(
    context: Context,
) {
    private val appContext = context.applicationContext

    fun setSystemAlarm(hour: Int, minute: Int, label: String = "Jarvis Alarm"): PhoneToolResult = runCatching {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
        PhoneToolResult(true, "Alarm set, sir.")
    }.getOrElse {
        PhoneToolResult(false, "I couldn't set that alarm right now, sir.")
    }

    fun setSystemTimer(seconds: Int, label: String = "Jarvis Timer"): PhoneToolResult = runCatching {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceAtLeast(1))
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
        PhoneToolResult(true, "Timer started, sir.")
    }.getOrElse {
        PhoneToolResult(false, "I couldn't start that timer right now, sir.")
    }

    fun navigateTo(destination: String): PhoneToolResult = runCatching {
        val uri = Uri.parse("google.navigation:q=${Uri.encode(destination)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
        PhoneToolResult(true, "Starting navigation, sir.")
    }.getOrElse {
        PhoneToolResult(false, "I couldn't launch Google Maps right now, sir.")
    }

    fun findMyPhone(): PhoneToolResult {
        CoroutineScope(Dispatchers.IO).launch {
            repeat(3) {
                TaskReminderChimePlayer.play(urgent = true, tone = AlertTone.PULSE_CHORD)
            }
        }
        return PhoneToolResult(true, "Right here, sir.")
    }

    /**
     * Places a call via [TelecomManager.placeCall] (works from lock screen when CALL_PHONE
     * is granted and policy allows it). Only call AFTER explicit voice confirmation!
     */
    fun placeConfirmedCall(phoneNumber: String): PhoneToolResult {
        val granted = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.CALL_PHONE,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return PhoneToolResult(false, "Phone call permission is not granted, sir.")
        }
        return runCatching {
            val tm = appContext.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            val uri = Uri.fromParts("tel", phoneNumber, null)
            tm.placeCall(uri, null)
            PhoneToolResult(true, "Calling now, sir.")
        }.getOrElse {
            PhoneToolResult(false, "Android blocked placing the call right now, sir.")
        }
    }
}
