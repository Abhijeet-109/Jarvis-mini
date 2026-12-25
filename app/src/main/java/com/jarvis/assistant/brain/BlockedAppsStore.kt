package com.jarvis.assistant.brain

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val isPaymentOrBank: Boolean,
    val isAllowed: Boolean,
)

/**
 * Persists user-toggled allowed/blocked apps in SharedPreferences so the user can
 * toggle ANY installed app ON/OFF right inside Settings -> Blocked Apps.
 */
class BlockedAppsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadBlockedPackages(): Set<String> =
        prefs.getStringSet(KEY_BLOCKED, PolicyGate.DEFAULT_BLOCKED_PACKAGES)
            ?.toSet()
            ?: PolicyGate.DEFAULT_BLOCKED_PACKAGES

    fun setAppAllowed(packageName: String, allowed: Boolean) {
        val updated = loadBlockedPackages().toMutableSet()
        if (allowed) {
            updated.remove(packageName)
        } else {
            updated.add(packageName)
        }
        prefs.edit().putStringSet(KEY_BLOCKED, updated).apply()
    }

    fun isBlocked(packageName: String): Boolean =
        loadBlockedPackages().contains(packageName)

    fun listInstalledApps(): List<InstalledAppItem> {
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        val blocked = loadBlockedPackages()
        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == appContext.packageName) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                val isPay = pkg in PolicyGate.DEFAULT_BLOCKED_PACKAGES
                InstalledAppItem(
                    packageName = pkg,
                    label = label,
                    isPaymentOrBank = isPay,
                    isAllowed = pkg !in blocked,
                )
            }
            .distinctBy { it.packageName }
            .sortedWith(compareByDescending<InstalledAppItem> { it.isPaymentOrBank }.thenBy { it.label.lowercase() })
    }

    private companion object {
        const val PREFS_NAME = "jarvis_blocked_apps"
        const val KEY_BLOCKED = "blocked_packages"
    }
}
