package com.jarvis.assistant.brain

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Replaces Gemma's live-value placeholders ({time}, {date}, {battery}, {ram}, {storage})
 * with real values read directly from Android so Jarvis never speaks literal "{time}".
 */
object TemplatePlaceholderFiller {
    private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val dateFmt = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)

    fun fill(
        template: String,
        time: String,
        date: String,
        battery: String? = null,
        ram: String? = null,
        storage: String? = null,
    ): String {
        if ('{' !in template) return template
        var out = template
            .replace("{time}", time, ignoreCase = true)
            .replace("{date}", date, ignoreCase = true)
        battery?.let { out = out.replace("{battery}", it, ignoreCase = true) }
        ram?.let { out = out.replace("{ram}", it, ignoreCase = true) }
        storage?.let { out = out.replace("{storage}", it, ignoreCase = true) }
        return out
    }

    fun fillFromAndroid(context: Context, template: String): String {
        if ('{' !in template) return template
        val nowTime = LocalTime.now().format(timeFmt)
        val nowDate = LocalDate.now().format(dateFmt)
        val battery = if (template.contains("{battery}", ignoreCase = true)) readBatteryPct(context) else null
        val ram = if (template.contains("{ram}", ignoreCase = true)) readFreeRam(context) else null
        val storage = if (template.contains("{storage}", ignoreCase = true)) readFreeStorage() else null
        return fill(template, nowTime, nowDate, battery, ram, storage)
    }

    private fun readBatteryPct(context: Context): String {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return "unknown"
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return "unknown"
        return "${(level * 100) / scale} percent"
    }

    private fun readFreeRam(context: Context): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return "unknown"
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val availGb = info.availMem / (1024.0 * 1024.0 * 1024.0)
        return "%.1f GB free".format(Locale.ENGLISH, availGb)
    }

    private fun readFreeStorage(): String {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)
            "%.1f GB free".format(Locale.ENGLISH, freeGb)
        }.getOrDefault("unknown")
    }
}
