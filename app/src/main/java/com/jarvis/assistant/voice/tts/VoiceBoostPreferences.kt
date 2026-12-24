package com.jarvis.assistant.voice.tts

import android.content.Context

/**
 * Pure gain mapping for the "Voice boost" slider (0f..1f).
 * Keeps pitch and device system volume completely untouched.
 */
object VoiceBoostMath {
    const val DEFAULT_BOOST = 0.65f
    const val DEFAULT_ALERT_VOLUME = 0.85f

    /** Cartesia `generation_config.volume` (1.0 .. 1.5). */
    fun cartesiaVolume(boost: Float): Float =
        (1.0f + boost.coerceIn(0f, 1f) * 0.5f).coerceIn(1.0f, 1.5f)

    /** Mild Android [android.media.audiofx.LoudnessEnhancer] gain in millibels (0 .. 900 mB). */
    fun loudnessGainMb(boost: Float): Int =
        (boost.coerceIn(0f, 1f) * 900f).toInt().coerceIn(0, 900)

    /** Alert playback AudioTrack gain (0.25 .. 1.0) applied on USAGE_ALARM. */
    fun alertVolumeScale(alertVolume: Float): Float =
        (0.25f + alertVolume.coerceIn(0f, 1f) * 0.75f).coerceIn(0.25f, 1.0f)
}

class VoiceBoostPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadBoost(): Float =
        prefs.getFloat(KEY_BOOST, VoiceBoostMath.DEFAULT_BOOST).coerceIn(0f, 1f)

    fun saveBoost(value: Float) {
        prefs.edit().putFloat(KEY_BOOST, value.coerceIn(0f, 1f)).apply()
    }

    fun loadAlertVolume(): Float =
        prefs.getFloat(KEY_ALERT_VOLUME, VoiceBoostMath.DEFAULT_ALERT_VOLUME).coerceIn(0f, 1f)

    fun saveAlertVolume(value: Float) {
        prefs.edit().putFloat(KEY_ALERT_VOLUME, value.coerceIn(0f, 1f)).apply()
    }

    private companion object {
        const val PREFS_NAME = "jarvis_voice_boost"
        const val KEY_BOOST = "voice_boost"
        const val KEY_ALERT_VOLUME = "alert_volume"
    }
}
