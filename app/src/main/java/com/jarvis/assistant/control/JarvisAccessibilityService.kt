package com.jarvis.assistant.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * AccessibilityService providing screen lock (`GLOBAL_ACTION_LOCK_SCREEN`),
 * gesture swipe-up, and multi-window SystemUI PIN lookup + gesture tapping
 * tuned for Android 12 / Realme UI ColorOS keyguards.
 */
class JarvisAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "JarvisAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun performLockScreen(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }

    fun swipeUpToShowPinPad(): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val startY = dm.heightPixels * 0.80f
        val endY = dm.heightPixels * 0.28f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    /** Collects roots from all interactive windows (keyguard PIN pad often sits in an overlay window). */
    private fun allWindowRoots(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            windows?.forEach { w ->
                w.root?.let { roots.add(it) }
            }
        }
        rootInActiveWindow?.let { active ->
            if (roots.none { it == active }) roots.add(active)
        }
        return roots
    }

    fun findAvailableDigitKeys(): Set<Char> {
        val found = mutableSetOf<Char>()
        for (d in '0'..'9') {
            if (findDigitNode(d) != null) found.add(d)
        }
        Log.d(TAG, "Keypad scan found ${found.size}/10 digits: $found")
        return found
    }

    fun findDigitNode(digit: Char): AccessibilityNodeInfo? {
        val candidateIds = listOf(
            "com.android.systemui:id/key$digit",
            "com.android.systemui:id/digit_$digit",
            "com.android.systemui:id/key_$digit",
            "com.oplus.systemui:id/key$digit",
        )
        val roots = allWindowRoots()
        for (root in roots) {
            for (id in candidateIds) {
                val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
                val hit = nodes?.firstOrNull { isVisibleOnScreen(it) }
                if (hit != null) return hit
            }
        }
        for (root in roots) {
            findByTextOrDesc(root, digit.toString(), requireSystemUi = true)?.let { return it }
        }
        return null
    }

    fun findEnterNode(): AccessibilityNodeInfo? {
        val candidateIds = listOf(
            "com.android.systemui:id/key_enter",
            "com.android.systemui:id/keyEnter",
            "com.oplus.systemui:id/key_enter",
        )
        val roots = allWindowRoots()
        for (root in roots) {
            for (id in candidateIds) {
                val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
                val hit = nodes?.firstOrNull { isVisibleOnScreen(it) }
                if (hit != null) return hit
            }
        }
        for (target in listOf("enter", "ok", "done", "unlock")) {
            for (root in roots) {
                findByTextOrDesc(root, target, requireSystemUi = false)?.let { return it }
            }
        }
        return null
    }

    /**
     * Taps each PIN digit asynchronously via screen-coordinate gesture (center of bounds)
     * so ColorOS SystemUI keyguards register every digit reliably without blocking main thread.
     */
    fun enterPinAsync(
        pin: String,
        onComplete: (allEntered: Boolean, foundCount: Int) -> Unit,
    ) {
        val digits = pin.filter { it.isDigit() }
        if (digits.isEmpty()) {
            onComplete(false, 0)
            return
        }
        val available = findAvailableDigitKeys()
        if (digits.any { it !in available }) {
            // Try swiping up once to expose the PIN pad if not yet visible.
            swipeUpToShowPinPad()
            mainHandler.postDelayed({
                val retryAvailable = findAvailableDigitKeys()
                if (digits.any { it !in retryAvailable }) {
                    onComplete(false, retryAvailable.size)
                } else {
                    tapDigitsSequentially(digits, 0, retryAvailable.size, onComplete)
                }
            }, 550L)
            return
        }
        tapDigitsSequentially(digits, 0, available.size, onComplete)
    }

    private fun tapDigitsSequentially(
        digits: String,
        index: Int,
        foundCount: Int,
        onComplete: (Boolean, Int) -> Unit,
    ) {
        if (index >= digits.length) {
            // Press Enter/OK if present (some 6-digit ColorOS pads auto-submit, so optional).
            findEnterNode()?.let { enterNode ->
                tapNodeCenter(enterNode)
            }
            onComplete(true, foundCount)
            return
        }
        val node = findDigitNode(digits[index])
        if (node == null) {
            onComplete(false, foundCount)
            return
        }
        val tapped = tapNodeCenter(node) || runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        if (!tapped) {
            onComplete(false, foundCount)
            return
        }
        mainHandler.postDelayed({
            tapDigitsSequentially(digits, index + 1, foundCount, onComplete)
        }, DIGIT_TAP_GAP_MS)
    }

    private fun tapNodeCenter(node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.isEmpty || rect.centerX() <= 0 || rect.centerY() <= 0) return false
        val path = Path().apply { moveTo(rect.exactCenterX(), rect.exactCenterY()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 45L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun isVisibleOnScreen(node: AccessibilityNodeInfo): Boolean {
        val r = Rect()
        node.getBoundsInScreen(r)
        return !r.isEmpty && r.width() > 10 && r.height() > 10
    }

    private fun findByTextOrDesc(
        node: AccessibilityNodeInfo?,
        target: String,
        requireSystemUi: Boolean,
    ): AccessibilityNodeInfo? {
        if (node == null) return null
        val pkg = node.packageName?.toString().orEmpty()
        if (requireSystemUi && !pkg.contains("systemui", ignoreCase = true)) {
            // Still traverse children in case root package differs.
        } else {
            val txt = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            if ((txt == target || desc == target) && isVisibleOnScreen(node)) {
                return node
            }
        }
        for (i in 0 until node.childCount) {
            findByTextOrDesc(node.getChild(i), target, requireSystemUi)?.let { return it }
        }
        return null
    }

    companion object {
        private const val TAG = "JarvisA11y"
        private const val DIGIT_TAP_GAP_MS = 120L

        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set
    }
}
