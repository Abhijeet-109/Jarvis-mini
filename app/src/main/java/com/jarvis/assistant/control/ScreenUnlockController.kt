package com.jarvis.assistant.control

/**
 * Abstract driver enabling full unit-testing of unlock attempts & dry-run logic
 * with a fake accessibility service.
 */
interface LockScreenDriver {
    fun wakeScreen()
    fun swipeUpToPinPad()
    fun findAvailableDigitKeys(): Set<Char>
    fun tapDigit(digit: Char): Boolean
    fun tapEnterIfPresent(): Boolean
    fun isDeviceLocked(): Boolean
    fun lockScreenNow(): Boolean
}

sealed interface UnlockOutcome {
    data object Unlocked : UnlockOutcome
    data class DryRunReport(val foundDigits: Set<Char>) : UnlockOutcome
    data class PausedAfterMaxAttempts(val attempts: Int) : UnlockOutcome
    data class Failed(val reason: String, val remainingAttempts: Int) : UnlockOutcome
}

/**
 * Deterministic voice-unlock state controller enforcing:
 *  - Max 2 failed attempts before pausing voice unlock until one successful unlock.
 *  - Optional dry-run mode that wakes & reports found PIN digits WITHOUT typing.
 *  - Post-entry verification via `isDeviceLocked()`.
 */
class ScreenUnlockController(
    private val driver: LockScreenDriver,
    private val maxFailedAttempts: Int = 2,
) {
    var failedAttempts: Int = 0
        private set

    val isPaused: Boolean get() = failedAttempts >= maxFailedAttempts

    fun resetAfterSuccess() {
        failedAttempts = 0
    }

    fun dryRun(): UnlockOutcome.DryRunReport {
        driver.wakeScreen()
        driver.swipeUpToPinPad()
        return UnlockOutcome.DryRunReport(driver.findAvailableDigitKeys())
    }

    fun attemptUnlock(pin: String): UnlockOutcome {
        if (isPaused) return UnlockOutcome.PausedAfterMaxAttempts(failedAttempts)
        if (!driver.isDeviceLocked()) {
            resetAfterSuccess()
            return UnlockOutcome.Unlocked
        }
        driver.wakeScreen()
        driver.swipeUpToPinPad()
        val found = driver.findAvailableDigitKeys()
        if (pin.any { it !in found }) {
            failedAttempts++
            return UnlockOutcome.Failed(
                reason = "Missing PIN keypad nodes (${found.size}/10 found).",
                remainingAttempts = (maxFailedAttempts - failedAttempts).coerceAtLeast(0),
            )
        }
        for (ch in pin) {
            if (!driver.tapDigit(ch)) {
                failedAttempts++
                return UnlockOutcome.Failed(
                    reason = "Failed tapping keypad digit.",
                    remainingAttempts = (maxFailedAttempts - failedAttempts).coerceAtLeast(0),
                )
            }
        }
        driver.tapEnterIfPresent()
        return if (!driver.isDeviceLocked()) {
            resetAfterSuccess()
            UnlockOutcome.Unlocked
        } else {
            failedAttempts++
            if (isPaused) {
                UnlockOutcome.PausedAfterMaxAttempts(failedAttempts)
            } else {
                UnlockOutcome.Failed(
                    reason = "Device remained locked after PIN entry.",
                    remainingAttempts = (maxFailedAttempts - failedAttempts).coerceAtLeast(0),
                )
            }
        }
    }

    fun lockScreen(): Boolean = driver.lockScreenNow()
}
