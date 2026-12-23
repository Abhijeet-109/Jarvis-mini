package com.jarvis.assistant.voice.wakeword

import android.content.Context

/**
 * Persists user-configurable wake-word settings locally.
 */
class WakeWordPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSensitivity(): Float =
        prefs.getFloat(KEY_SENSITIVITY, WakeSensitivityConfig.DEFAULT_SENSITIVITY)
            .coerceIn(0f, 1f)

    fun saveSensitivity(value: Float) {
        prefs.edit()
            .putFloat(KEY_SENSITIVITY, value.coerceIn(0f, 1f))
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "jarvis_wake_prefs"
        const val KEY_SENSITIVITY = "wake_sensitivity"
    }
}
