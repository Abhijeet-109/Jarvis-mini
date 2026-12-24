package com.jarvis.assistant.voice.tts

import android.content.Context

/**
 * Pure gain mapping for the "Voice boost" slider (0f..1f).
 * Keeps pitch and device system volume completely untouched.
 */
object VoiceBoostMath {
    const val DEFAULT_BOOST = 0.65f

    /** Cartesia `generation_config.volume` (1.0 .. 1.5). */
    fun cartesiaVolume(boost: Float): Float =
        (1.0f + boost.coerceIn(0f, 1f) * 0.5f).coerceIn(1.0f, 1.5f)

    /** Mild Android [android.media.audiofx.LoudnessEnhancer] gain in millibels (0 .. 900 mB). */
    fun loudnessGainMb(boost: Float): Int =
        (boost.coerceIn(0f, 1f) * 900f).toInt().coerceIn(0, 900)
}

class VoiceBoostPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadBoost(): Float =
        prefs.getFloat(KEY_BOOST, VoiceBoostMath.DEFAULT_BOOST).coerceIn(0f, 1f)

    fun saveBoost(value: Float) {
        prefs.edit().putFloat(KEY_BOOST, value.coerceIn(0f, 1f)).apply()
    }

    private companion object {
        const val PREFS_NAME = "jarvis_voice_boost"
        const val KEY_BOOST = "voice_boost"
    }
}
