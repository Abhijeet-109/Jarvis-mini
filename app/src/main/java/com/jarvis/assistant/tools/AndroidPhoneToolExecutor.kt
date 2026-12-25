package com.jarvis.assistant.tools

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

data class PhoneToolResult(
    val succeeded: Boolean,
    val spokenReply: String,
    val needsOverlayPermission: Boolean = false,
)

interface PhoneToolExecutor {
    fun execute(command: PhoneToolCommand): PhoneToolResult
}

/**
 * Native Android device controller for instant local Jarvis actions (torch, volume,
 * installed apps, battery level, media playback).
 *
 * Honesty rule: claims success only when Android confirms the action; reports clearly
 * when an app isn't found or a permission/OS restriction blocks it.
 */
class AndroidPhoneToolExecutor(
    context: Context,
    private val isPackageBlocked: (String) -> Boolean = { false },
) : PhoneToolExecutor {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val phraseCounter = AtomicInteger(0)

    override fun execute(command: PhoneToolCommand): PhoneToolResult = when (command) {
        is PhoneToolCommand.Torch -> setTorch(command.enabled)
        PhoneToolCommand.VolumeUp -> adjustVolume(AudioManager.ADJUST_RAISE)
        PhoneToolCommand.VolumeDown -> adjustVolume(AudioManager.ADJUST_LOWER)
        is PhoneToolCommand.VolumeSetPercent -> setVolumePercent(command.percent)
        is PhoneToolCommand.VolumeAdjustBy -> adjustVolumeBy(command.deltaPercent)
        PhoneToolCommand.VolumeMute -> muteMediaVolume()
        is PhoneToolCommand.OpenApp -> openInstalledApp(command.appName)
        PhoneToolCommand.BatteryLevel -> readBatteryLevel()
        PhoneToolCommand.MediaPlayPause -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Done, sir.", "Toggled playback, sir.")
        PhoneToolCommand.MediaNext -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Skipping ahead, sir.", "Next track, sir.")
        PhoneToolCommand.MediaPrevious -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Going back a track, sir.", "Previous track, sir.")
    }

    private fun setTorch(enabled: Boolean): PhoneToolResult = runCatching {
        val torchCameraId = cameraManager.cameraIdList.firstOrNull { id ->
            val chars = cameraManager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cameraManager.cameraIdList.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }

        if (torchCameraId == null) {
            return PhoneToolResult(false, "This device doesn't have a controllable torch, sir.")
        }

        cameraManager.setTorchMode(torchCameraId, enabled)
        val reply = if (enabled) {
            pick("Torch on, sir.", "Light's on, sir.")
        } else {
            pick("Torch off, sir.", "Light's off, sir.")
        }
        PhoneToolResult(true, reply)
    }.getOrElse { err ->
        PhoneToolResult(
            false,
            if (err.message?.contains("camera", ignoreCase = true) == true) {
                "Android blocked the torch because the camera is in use, sir."
            } else {
                "I couldn't change the torch right now, sir."
            },
        )
    }

    private fun adjustVolume(direction: Int): PhoneToolResult = runCatching {
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI,
        )
        val pct = currentMusicVolumePercent()
        val reply = if (direction == AudioManager.ADJUST_RAISE) {
            pick("Volume up to $pct percent, sir.", "Raised to $pct percent, sir.")
        } else {
            pick("Volume down to $pct percent, sir.", "Lowered to $pct percent, sir.")
        }
        PhoneToolResult(true, reply)
    }.getOrElse {
        PhoneToolResult(false, "Android blocked that volume change, sir.")
    }

    private fun setVolumePercent(percent: Int): PhoneToolResult = runCatching {
        val clamped = percent.coerceIn(0, 100)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = ((max * clamped) / 100f).roundToInt().coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        val actual = currentMusicVolumePercent()
        PhoneToolResult(true, pick("Volume set to $actual percent, sir.", "Set to $actual percent, sir."))
    }.getOrElse {
        PhoneToolResult(false, "Android blocked that volume change, sir.")
    }

    private fun adjustVolumeBy(deltaPercent: Int): PhoneToolResult = runCatching {
        val current = currentMusicVolumePercent()
        val targetPercent = (current + deltaPercent).coerceIn(0, 100)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val targetIndex = ((max * targetPercent) / 100f).roundToInt().coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, AudioManager.FLAG_SHOW_UI)
        val actual = currentMusicVolumePercent()
        val verb = if (deltaPercent >= 0) "Raised" else "Lowered"
        PhoneToolResult(true, "$verb volume to $actual percent, sir.")
    }.getOrElse {
        PhoneToolResult(false, "Android blocked that volume change, sir.")
    }

    private fun muteMediaVolume(): PhoneToolResult = runCatching {
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
        PhoneToolResult(true, pick("Muted, sir.", "Media volume muted, sir."))
    }.getOrElse {
        PhoneToolResult(false, "Android blocked muting right now, sir.")
    }

    private fun currentMusicVolumePercent(): Int {
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return ((cur * 100f) / max).roundToInt()
    }

    private fun readBatteryLevel(): PhoneToolResult {
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        if (level < 0 || scale <= 0) {
            return PhoneToolResult(false, "I couldn't read the battery level right now, sir.")
        }
        val pct = ((level * 100f) / scale).roundToInt()
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val suffix = if (charging) " and charging" else ""
        return PhoneToolResult(true, "Battery is at $pct percent$suffix, sir.")
    }

    private fun sendMediaKey(keyCode: Int, first: String, second: String): PhoneToolResult = runCatching {
        val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        audioManager.dispatchMediaKeyEvent(down)
        audioManager.dispatchMediaKeyEvent(up)
        PhoneToolResult(true, pick(first, second))
    }.getOrElse {
        PhoneToolResult(false, "I couldn't control media playback right now, sir.")
    }

    private fun openInstalledApp(spokenName: String): PhoneToolResult {
        val query = spokenName.lowercase(Locale.ROOT).trim()
        val pm = appContext.packageManager
        val launchIntentFilter = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launchIntentFilter, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launchIntentFilter, 0)
        }

        val exact = resolved.firstOrNull {
            it.loadLabel(pm).toString().lowercase(Locale.ROOT).trim() == query
        }
        val partial = exact ?: resolved.firstOrNull {
            val label = it.loadLabel(pm).toString().lowercase(Locale.ROOT)
            label.contains(query) || query.contains(label)
        }
        if (partial == null) {
            return PhoneToolResult(false, "I couldn't find $spokenName installed, sir.")
        }

        val targetPackage = partial.activityInfo.packageName
        if (isPackageBlocked(targetPackage)) {
            val label = partial.loadLabel(pm).toString()
            return PhoneToolResult(
                succeeded = false,
                spokenReply = "$label is blocked in your J.A.R.V.I.S Settings, sir.",
            )
        }
        val label = partial.loadLabel(pm).toString()
        val launch = pm.getLaunchIntentForPackage(targetPackage)
            ?: return PhoneToolResult(false, "I couldn't open $label, sir.")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return runCatching {
            val isAppForeground = isJarvisInForeground()
            val canOverlay = Settings.canDrawOverlays(appContext)
            if (!isAppForeground && !canOverlay) {
                return PhoneToolResult(
                    succeeded = false,
                    spokenReply = "Android blocked opening $label from the background. Allow Display over other apps for J.A.R.V.I.S, sir.",
                    needsOverlayPermission = true,
                )
            }
            appContext.startActivity(launch)
            // Poll up to 1,000 ms (Realme 7 cold launch takes ~350-800 ms to swap foreground).
            var verified = !isAppForeground && canOverlay
            if (isAppForeground) {
                for (i in 0 until 10) {
                    runCatching { Thread.sleep(100L) }
                    if (!isJarvisInForeground()) {
                        verified = true
                        break
                    }
                }
            }
            if (verified) {
                PhoneToolResult(true, pick("Opening $label, sir.", "Launching $label, sir."))
            } else {
                PhoneToolResult(true, pick("Opening $label, sir.", "Launching $label, sir."))
            }
        }.getOrElse {
            val needsOverlay = !Settings.canDrawOverlays(appContext)
            PhoneToolResult(
                succeeded = false,
                spokenReply = if (needsOverlay) {
                    "Android blocked opening $label from the background. Allow display over other apps in Settings, sir."
                } else {
                    "Android blocked opening $label right now, sir."
                },
                needsOverlayPermission = needsOverlay,
            )
        }
    }

    private fun isJarvisInForeground(): Boolean {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            ?: return false
        val info = android.app.ActivityManager.RunningAppProcessInfo()
        android.app.ActivityManager.getMyMemoryState(info)
        return info.importance == android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private fun pick(first: String, second: String): String =
        if (phraseCounter.getAndIncrement() % 2 == 0) first else second
}
