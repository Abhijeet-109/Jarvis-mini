package com.jarvis.assistant.control

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Minimal, zero-UI transparent Activity solely for waking the display and
 * triggering Android's PIN keypad during an explicit voice-unlock request.
 *
 * Guarantees single-shot callback delivery via [AtomicBoolean] and auto-finishes
 * within 6 seconds so it can never hang or retain a PIN in memory.
 */
class UnlockWakeActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val callbackFired = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            )
        }

        val pinToEnter = pendingPin
        pendingPin = null
        val callback = pendingCallback
        pendingCallback = null

        fun finishOnce(success: Boolean, spoken: String) {
            if (callbackFired.compareAndSet(false, true)) {
                callback?.invoke(success, spoken)
            }
            if (!isFinishing) finish()
        }

        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km == null || !km.isKeyguardLocked) {
            finishOnce(true, "Already unlocked, sir.")
            return
        }

        // Hard safety timeout so activity always exits and clears state.
        handler.postDelayed({
            finishOnce(false, "Unlock timed out, sir.")
        }, 6_000L)

        Log.d(TAG, "UnlockWakeActivity waking screen and requesting keyguard PIN pad")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            km.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        Log.d(TAG, "Keyguard dismissed cleanly")
                        finishOnce(true, "Unlocked, sir.")
                    }

                    override fun onDismissCancelled() {
                        Log.d(TAG, "Keyguard dismiss cancelled")
                        finishOnce(false, "Unlock cancelled, sir.")
                    }

                    override fun onDismissError() {
                        Log.w(TAG, "Keyguard dismiss error")
                        finishOnce(false, "Android could not dismiss the lock screen, sir.")
                    }
                },
            )
        }

        handler.postDelayed({
            if (callbackFired.get()) return@postDelayed
            val a11y = JarvisAccessibilityService.instance
            if (a11y == null) {
                finishOnce(false, "Enable Accessibility Service in Settings first, sir.")
                return@postDelayed
            }
            if (!pinToEnter.isNullOrBlank()) {
                a11y.enterPinAsync(pinToEnter) { entered, foundCount ->
                    if (!entered) {
                        finishOnce(false, "I could only see $foundCount of 10 PIN keys on your lock screen, sir.")
                        return@enterPinAsync
                    }
                    handler.postDelayed({
                        val unlocked = !km.isKeyguardLocked
                        finishOnce(
                            unlocked,
                            if (unlocked) "Unlocked, sir." else "That PIN did not unlock your phone, sir.",
                        )
                    }, 550L)
                }
            } else {
                a11y.swipeUpToShowPinPad()
                finish()
            }
        }, 700L)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "JarvisUnlock"

        @Volatile
        private var pendingPin: String? = null

        @Volatile
        private var pendingCallback: ((success: Boolean, spoken: String) -> Unit)? = null

        fun launch(
            context: Context,
            pin: String?,
            onResult: (success: Boolean, spoken: String) -> Unit,
        ) {
            pendingPin = pin
            pendingCallback = onResult
            val intent = Intent(context.applicationContext, UnlockWakeActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                )
            }
            runCatching {
                context.applicationContext.startActivity(intent)
            }.onFailure { err ->
                Log.w(TAG, "Failed launching UnlockWakeActivity: ${err.message}")
                pendingPin = null
                pendingCallback = null
                onResult(false, "Android blocked waking the lock screen, sir.")
            }
        }
    }
}
