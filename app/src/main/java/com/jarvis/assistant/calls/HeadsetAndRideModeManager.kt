package com.jarvis.assistant.calls

import android.content.Context
import android.media.AudioManager

/**
 * Manages Bluetooth headset routing (SCO/communication device strictly while active,
 * then releases so music resumes) and Ride Mode preferences.
 */
class HeadsetAndRideModeManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    var rideModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_RIDE_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_RIDE_MODE, value).apply()

    var rideModeDeviceName: String
        get() = prefs.getString(KEY_RIDE_DEVICE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_RIDE_DEVICE, value.trim()).apply()

    var lockScreenCallPolicy: LockScreenCallPolicy
        get() = runCatching {
            LockScreenCallPolicy.valueOf(
                prefs.getString(KEY_LOCK_CALL_POLICY, LockScreenCallPolicy.ALL_CONTACTS.name).orEmpty(),
            )
        }.getOrDefault(LockScreenCallPolicy.ALL_CONTACTS)
        set(value) = prefs.edit().putString(KEY_LOCK_CALL_POLICY, value.name).apply()

    /** Opt-in (default OFF) setting to cache favourite contacts' FIRST NAMES only with Cartesia. */
    var allowFavoriteFirstNameCartesia: Boolean
        get() = prefs.getBoolean(KEY_FAV_FIRST_NAME_CARTESIA, false)
        set(value) = prefs.edit().putBoolean(KEY_FAV_FIRST_NAME_CARTESIA, value).apply()

    @Suppress("DEPRECATION")
    fun routeMicToHeadsetIfConnected() {
        runCatching {
            if (audioManager.isBluetoothScoAvailableOffCall && !audioManager.isBluetoothScoOn) {
                audioManager.startBluetoothSco()
                audioManager.isBluetoothScoOn = true
            }
        }
    }

    @Suppress("DEPRECATION")
    fun releaseHeadsetRoute() {
        runCatching {
            if (audioManager.isBluetoothScoOn) {
                audioManager.isBluetoothScoOn = false
                audioManager.stopBluetoothSco()
            }
        }
    }

    private companion object {
        const val PREFS_NAME = "jarvis_calls_and_ride"
        const val KEY_RIDE_MODE = "ride_mode_enabled"
        const val KEY_RIDE_DEVICE = "ride_mode_bt_device"
        const val KEY_LOCK_CALL_POLICY = "lock_call_policy"
        const val KEY_FAV_FIRST_NAME_CARTESIA = "allow_fav_first_name_cartesia"
    }
}
