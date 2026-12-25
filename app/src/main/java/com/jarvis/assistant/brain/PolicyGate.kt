package com.jarvis.assistant.brain

import java.util.Locale

sealed interface PolicyDecision {
    data object Allow : PolicyDecision
    data class RequireConfirmation(val reason: String) : PolicyDecision
    data class Deny(val reason: String, val spoken: String) : PolicyDecision
}

/**
 * Single centralized safety & privacy policy gate.
 *
 * - Hard-blocks opening, reading, or interacting with UPI, banking, and payment apps
 *   plus any user-added blocked packages in Settings.
 * - Deletion / temp-cache cleanup tools are allowed ONLY when explicitly approved by the user.
 */
class PolicyGate(
    private val extraBlockedPackages: () -> Set<String> = { emptySet() },
) {
    fun isPackageBlocked(packageName: String): Boolean {
        val pkg = packageName.lowercase(Locale.ROOT).trim()
        if (pkg.isEmpty()) return false
        return pkg in DEFAULT_BLOCKED_PACKAGES ||
            extraBlockedPackages().any { it.lowercase(Locale.ROOT).trim() == pkg } ||
            BLOCKED_KEYWORDS.any { pkg.contains(it) }
    }

    fun evaluate(
        call: ToolCall,
        isDeviceLocked: Boolean,
        userApproved: Boolean = false,
        targetPackage: String? = null,
    ): PolicyDecision {
        // 1. Hard-block UPI / banking / payment packages regardless of approval or lock state.
        if (targetPackage != null && isPackageBlocked(targetPackage)) {
            return PolicyDecision.Deny(
                reason = "Blocked payment/banking package: $targetPackage",
                spoken = "I'm blocked from accessing payment or banking apps, sir.",
            )
        }
        val appArg = (call.args["name"] as? String)?.lowercase(Locale.ROOT).orEmpty()
        if (call.tool == "open_app" && BLOCKED_APP_NAMES.any { appArg.contains(it) }) {
            return PolicyDecision.Deny(
                reason = "Blocked payment/banking app name: $appArg",
                spoken = "I'm blocked from opening payment or banking apps, sir.",
            )
        }

        // 2. Explicit user-approval gate for deletion / cache cleanup.
        if (call.tool == "clear_temp_cache" && !userApproved) {
            return PolicyDecision.RequireConfirmation(
                reason = "Approval required before deleting temporary files.",
            )
        }

        // 3. Call confirmation always applies.
        if (call.tool == "call_contact" && !userApproved) {
            return PolicyDecision.RequireConfirmation("Confirm call before dialling.")
        }

        // 4. Lock confirmation always applies.
        if (call.tool == "lock_phone" && !userApproved) {
            return PolicyDecision.RequireConfirmation("Confirm before locking the screen.")
        }

        // 5. Disallow open_app / navigate while locked.
        if (isDeviceLocked && call.tool in setOf("open_app", "navigate", "clear_temp_cache")) {
            return PolicyDecision.Deny(
                reason = "Tool ${call.tool} blocked while locked",
                spoken = "Please unlock your phone first, sir.",
            )
        }

        return PolicyDecision.Allow
    }

    companion object {
        val DEFAULT_BLOCKED_PACKAGES = setOf(
            "com.google.android.apps.nbu.paisa.user", // Google Pay
            "com.phonepe.app",                        // PhonePe
            "net.one97.paytm",                        // Paytm
            "in.org.npci.upiapp",                     // BHIM
            "com.dreamplug.androidapp",               // CRED
            "in.amazon.mShop.android.shopping",       // Amazon (Pay)
            "com.sbi.lotusintouch",                   // SBI YONO
            "com.csam.icici.bank.imobile",            // ICICI iMobile
            "com.snapwork.hdfc",                      // HDFC Bank
            "com.axis.mobile",                        // Axis Mobile
            "com.msf.kbank.mobile",                   // Kotak 811
        )
        private val BLOCKED_KEYWORDS = listOf("upi", "paisa", "phonepe", "paytm", "bhim", "netbank", "imobile", "yono")
        private val BLOCKED_APP_NAMES = listOf(
            "gpay", "google pay", "phonepe", "phone pe", "paytm", "bhim", "cred",
            "yono", "hdfc", "icici", "sbi", "axis bank", "kotak", "upi",
        )
    }
}
