package com.jarvis.assistant.voice.wakeword

import android.content.Context

/**
 * Persists user-configurable wake-word and background listening preferences locally.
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

    fun loadWakePhrase(): String =
        prefs.getString(KEY_WAKE_PHRASE, WakePhraseTokenizer.DEFAULT_PHRASE)
            ?.takeIf { it.isNotBlank() }
            ?: WakePhraseTokenizer.DEFAULT_PHRASE

    fun loadWakePhraseSpec(): String =
        prefs.getString(KEY_WAKE_PHRASE_SPEC, WakePhraseTokenizer.DEFAULT_ENCODED_SPEC)
            ?.takeIf { it.isNotBlank() }
            ?: WakePhraseTokenizer.DEFAULT_ENCODED_SPEC

    fun saveWakePhrase(displayPhrase: String, encodedSpec: String) {
        prefs.edit()
            .putString(KEY_WAKE_PHRASE, displayPhrase.trim())
            .putString(KEY_WAKE_PHRASE_SPEC, encodedSpec.trim())
            .apply()
    }

    fun loadAlwaysListening(): Boolean =
        prefs.getBoolean(KEY_ALWAYS_LISTENING, false)

    fun saveAlwaysListening(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_ALWAYS_LISTENING, enabled)
            .apply()
    }

    fun loadReadDetailsWhenLocked(): Boolean =
        prefs.getBoolean(KEY_READ_WHEN_LOCKED, false)

    fun saveReadDetailsWhenLocked(allowed: Boolean) {
        prefs.edit()
            .putBoolean(KEY_READ_WHEN_LOCKED, allowed)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "jarvis_wake_prefs"
        const val KEY_SENSITIVITY = "wake_sensitivity"
        const val KEY_WAKE_PHRASE = "wake_phrase_display"
        const val KEY_WAKE_PHRASE_SPEC = "wake_phrase_spec"
        const val KEY_ALWAYS_LISTENING = "always_listening_enabled"
        const val KEY_READ_WHEN_LOCKED = "read_details_when_locked"
    }
}
