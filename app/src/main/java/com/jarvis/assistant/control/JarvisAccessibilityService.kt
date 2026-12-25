package com.jarvis.assistant.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * AccessibilityService providing screen lock (`GLOBAL_ACTION_LOCK_SCREEN`),
 * gesture swipe-up, and 3-tier SystemUI PIN node lookup (`key0..9`/`key_enter`
 * -> digit text/contentDescription) strictly on-device.
 */
class JarvisAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "JarvisAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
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
        val path = Path().apply {
            moveTo(540f, 1850f)
            lineTo(540f, 650f)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 260L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun findDigitNode(digit: Char): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val sysId = "com.android.systemui:id/key$digit"
        root.findAccessibilityNodeInfosByViewId(sysId)?.firstOrNull()?.let { return it }
        return findByTextOrDesc(root, digit.toString())
    }

    fun findEnterNode(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        root.findAccessibilityNodeInfosByViewId("com.android.systemui:id/key_enter")?.firstOrNull()?.let { return it }
        return findByTextOrDesc(root, "enter") ?: findByTextOrDesc(root, "ok")
    }

    private fun findByTextOrDesc(node: AccessibilityNodeInfo?, target: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val txt = node.text?.toString()?.trim()?.lowercase().orEmpty()
        val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        if (txt == target || desc == target) return node
        for (i in 0 until node.childCount) {
            findByTextOrDesc(node.getChild(i), target)?.let { return it }
        }
        return null
    }

    companion object {
        private const val TAG = "JarvisA11y"

        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set
    }
}
